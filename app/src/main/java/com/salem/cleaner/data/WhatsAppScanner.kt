package com.salem.cleaner.data

import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext

enum class WaApp(val title: String, val pkg: String, val folder: String) {
    WHATSAPP("واتساب", "com.whatsapp", "WhatsApp"),
    BUSINESS("واتساب أعمال", "com.whatsapp.w4b", "WhatsApp Business"),
}

/**
 * suffix: يُضاف بعد اسم التطبيق، مثل "WhatsApp Images" أو "WhatsApp Business Images"
 * fixed: مجلدات بأسماء ثابتة داخل Media
 */
enum class WaCategory(
    val title: String,
    val desc: String,
    val suffix: String? = null,
    val fixed: List<String> = emptyList(),
    val grid: Boolean = false,
    val hasSent: Boolean = false,
) {
    IMAGES("الصور", "الصور المستلمة والمرسلة", suffix = "Images", grid = true, hasSent = true),
    VIDEO("الفيديوهات", "مقاطع الفيديو المستلمة والمرسلة", suffix = "Video", grid = true, hasSent = true),
    VOICE("الرسائل الصوتية", "التسجيلات الصوتية في المحادثات", suffix = "Voice Notes"),
    AUDIO("الملفات الصوتية", "الأغاني والمقاطع الصوتية", suffix = "Audio", hasSent = true),
    DOCUMENTS("المستندات", "PDF و Word وغيرها", suffix = "Documents", hasSent = true),
    GIFS("الصور المتحركة", "GIF", suffix = "Animated Gifs", grid = true, hasSent = true),
    VIDEO_NOTES("رسائل الفيديو", "رسائل الفيديو الدائرية", suffix = "Video Notes", grid = true),
    STICKERS("الملصقات", "الملصقات المستلمة", suffix = "Stickers", grid = true),
    STATUSES("الحالات المشاهدة", "نسخ مؤقتة من الحالات التي شاهدتها", fixed = listOf(".Statuses"), grid = true),
    PROFILE("صور الملفات الشخصية", "صور جهات الاتصال", suffix = "Profile Photos", grid = true),
    CACHE("ملفات مؤقتة", "صور مصغرة ومعاينات روابط", fixed = listOf(".Thumbs", ".Links", ".Shared", ".trash")),
    OLD_BACKUPS("النسخ الاحتياطية القديمة", "نسخ المحادثات اليومية القديمة (msgstore-تاريخ)"),
    ;

    fun folderNames(app: WaApp): List<String> =
        fixed + listOfNotNull(suffix?.let { "${app.folder} $it" })
}

data class WaResult(
    val app: WaApp,
    val bases: List<String>,
    val categories: Map<WaCategory, List<FileItem>>,
    val duplicates: List<DuplicateGroup>,
) {
    val totalSize: Long by lazy { categories.values.sumOf { l -> l.sumOf { it.size } } }
    val totalCount: Int by lazy { categories.values.sumOf { it.size } }
    val duplicatesWasted: Long by lazy { duplicates.sumOf { it.wasted } }
    private val sizeMap: Map<String, Long> by lazy {
        categories.values.flatten().associate { it.path to it.size }
    }

    fun files(c: WaCategory): List<FileItem> = categories[c].orEmpty()
    fun sizeOf(c: WaCategory): Long = files(c).sumOf { it.size }
    fun sizeOf(paths: Collection<String>): Long = paths.sumOf { sizeMap[it] ?: 0L }

    fun without(deleted: Set<String>): WaResult {
        if (deleted.isEmpty()) return this
        return copy(
            categories = categories.mapValues { (_, l) -> l.filterNot { it.path in deleted } },
            duplicates = duplicates.mapNotNull { g ->
                val left = g.files.filterNot { it.path in deleted }
                if (left.size > 1) g.copy(files = left) else null
            },
        )
    }
}

fun FileItem.isSent(): Boolean = path.contains("/Sent/")

object WhatsAppScanner {

    fun baseDirs(app: WaApp): List<File> {
        val root = Environment.getExternalStorageDirectory()
        return listOf(
            File(root, "Android/media/${app.pkg}/${app.folder}"), // أندرويد 11 وأحدث
            File(root, app.folder),                               // الإصدارات القديمة
        ).filter { it.isDirectory }
    }

    fun available(): List<WaApp> = WaApp.entries.filter { baseDirs(it).isNotEmpty() }

    suspend fun scan(app: WaApp, onProgress: (ScanProgress) -> Unit): WaResult = withContext(Dispatchers.IO) {
        val bases = baseDirs(app)
        val map = LinkedHashMap<WaCategory, MutableList<FileItem>>()
        var count = 0
        var last = 0L

        for (base in bases) {
            val media = File(base, "Media")
            for (cat in WaCategory.entries) {
                if (cat == WaCategory.OLD_BACKUPS) continue
                for (folder in cat.folderNames(app)) {
                    walk(File(media, folder)) { item ->
                        map.getOrPut(cat) { mutableListOf() }.add(item)
                        count++
                        val now = System.currentTimeMillis()
                        if (now - last > 120) {
                            last = now
                            onProgress(ScanProgress("جاري فحص ${app.title}…", count, item.path))
                        }
                    }
                }
            }
            // النسخ اليومية القديمة فقط — النسخة الحالية msgstore.db.crypt* لا تُلمس
            File(base, "Databases").listFiles()
                ?.filter { it.isFile && it.name.startsWith("msgstore-") }
                ?.forEach { f ->
                    map.getOrPut(WaCategory.OLD_BACKUPS) { mutableListOf() }.add(
                        FileItem(f.absolutePath, f.name, f.length(), f.lastModified(), FileCategory.OTHER)
                    )
                }
        }

        val dupSource = listOf(WaCategory.IMAGES, WaCategory.VIDEO, WaCategory.DOCUMENTS, WaCategory.AUDIO, WaCategory.GIFS)
            .flatMap { map[it].orEmpty() }
        val dups = FileScanner.findDuplicates(dupSource, onProgress)

        WaResult(
            app = app,
            bases = bases.map { it.absolutePath },
            categories = map.mapValues { (_, l) -> l.sortedByDescending { it.size } },
            duplicates = dups,
        )
    }

    private suspend fun walk(dir: File, sink: (FileItem) -> Unit) {
        if (!dir.isDirectory) return
        val stack = ArrayDeque<File>()
        stack.addLast(dir)
        while (stack.isNotEmpty()) {
            coroutineContext.ensureActive()
            val d = stack.removeLast()
            val children = d.listFiles() ?: continue
            for (c in children) {
                if (c.isDirectory) {
                    stack.addLast(c)
                } else if (c.name != ".nomedia") {
                    sink(FileItem(c.absolutePath, c.name, c.length(), c.lastModified(), FileScanner.categoryOf(c.name)))
                }
            }
        }
    }
}
