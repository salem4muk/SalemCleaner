package com.salem.cleaner.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

enum class FileCategory(val title: String) {
    IMAGE("الصور"),
    VIDEO("الفيديو"),
    AUDIO("الصوتيات"),
    DOCUMENT("المستندات"),
    ARCHIVE("الملفات المضغوطة"),
    APK("ملفات التثبيت APK"),
    OTHER("ملفات أخرى"),
}

enum class JunkType(val title: String, val desc: String) {
    TEMP("ملفات مؤقتة وسجلات", "tmp / log / bak وغيرها"),
    THUMBNAILS("الصور المصغرة المؤقتة", "مجلدات .thumbnails ويعاد إنشاؤها تلقائياً"),
    TRASH("سلة المحذوفات", "ملفات محذوفة تنتظر الحذف النهائي"),
    LOST("ملفات مفقودة LOST.DIR", "بقايا أخطاء بطاقة الذاكرة"),
    EMPTY_FILE("ملفات فارغة", "حجمها صفر"),
    EMPTY_FOLDER("مجلدات فارغة", "لا تحتوي على أي شيء"),
    APK("ملفات تثبيت APK", "غالباً لم تعد بحاجة إليها بعد التثبيت"),
}

data class FileItem(
    val path: String,
    val name: String,
    val size: Long,
    val modified: Long,
    val category: FileCategory,
    val isDir: Boolean = false,
)

data class JunkItem(val file: FileItem, val type: JunkType)

data class DuplicateGroup(val hash: String, val size: Long, val files: List<FileItem>) {
    val wasted: Long get() = size * (files.size - 1)
}

data class ScanProgress(
    val phase: String,
    val scanned: Int,
    val current: String,
    val fraction: Float? = null,
)

data class ScanResult(
    val allFiles: List<FileItem>,
    val junk: List<JunkItem>,
    val duplicates: List<DuplicateGroup>,
    val categoryTotals: Map<FileCategory, Pair<Int, Long>>,
    val durationMs: Long,
) {
    val totalSize: Long by lazy { allFiles.sumOf { it.size } }
    val junkSize: Long by lazy { junk.sumOf { it.file.size } }
    val duplicatesWasted: Long by lazy { duplicates.sumOf { it.wasted } }
    private val sizeMap: Map<String, Long> by lazy { allFiles.associate { it.path to it.size } }

    fun sizeOf(paths: Collection<String>): Long = paths.sumOf { sizeMap[it] ?: 0L }

    fun without(deleted: Set<String>): ScanResult {
        if (deleted.isEmpty()) return this
        val files = allFiles.filterNot { it.path in deleted }
        return copy(
            allFiles = files,
            junk = junk.filterNot { it.file.path in deleted },
            duplicates = duplicates.mapNotNull { g ->
                val left = g.files.filterNot { it.path in deleted }
                if (left.size > 1) g.copy(files = left) else null
            },
            categoryTotals = FileScanner.totals(files),
        )
    }
}

object FileScanner {

    private const val CHUNK = 64 * 1024

    private val imageExt = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "tiff")
    private val videoExt = setOf("mp4", "mkv", "avi", "mov", "3gp", "webm", "flv", "wmv", "m4v", "ts", "mpeg", "mpg")
    private val audioExt = setOf("mp3", "m4a", "aac", "wav", "ogg", "opus", "flac", "amr", "wma", "mid")
    private val docExt = setOf(
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "rtf", "odt", "ods", "odp", "csv", "epub", "md"
    )
    private val archiveExt = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "tgz")
    private val apkExt = setOf("apk", "xapk", "apks", "apkm")
    private val tempExt = setOf("tmp", "temp", "log", "bak", "old", "chk", "dmp", "crdownload", "part")

    /** مجلدات أساسية لا نقترح حذفها حتى لو كانت فارغة */
    private val protectedTop = setOf(
        "DCIM", "Download", "Downloads", "Pictures", "Music", "Movies", "Documents", "Alarms",
        "Notifications", "Podcasts", "Ringtones", "Audiobooks", "Recordings", "Android"
    )

    fun categoryOf(name: String): FileCategory {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            in imageExt -> FileCategory.IMAGE
            in videoExt -> FileCategory.VIDEO
            in audioExt -> FileCategory.AUDIO
            in docExt -> FileCategory.DOCUMENT
            in archiveExt -> FileCategory.ARCHIVE
            in apkExt -> FileCategory.APK
            else -> FileCategory.OTHER
        }
    }

    private fun junkTypeOf(item: FileItem): JunkType? {
        val p = item.path
        val ext = item.name.substringAfterLast('.', "").lowercase()
        return when {
            p.contains("/.thumbnails/", ignoreCase = true) -> JunkType.THUMBNAILS
            item.name.startsWith(".trashed-") -> JunkType.TRASH
            p.contains("/LOST.DIR/") -> JunkType.LOST
            // نتجاهل الملفات المخفية الفارغة مثل .nomedia لأنها مهمة
            item.size == 0L && !item.name.startsWith(".") -> JunkType.EMPTY_FILE
            ext in apkExt -> JunkType.APK
            ext in tempExt -> JunkType.TEMP
            else -> null
        }
    }

    private fun isProtectedDir(rel: String): Boolean {
        if (rel.isEmpty()) return true
        if (rel.startsWith("Android/") || rel == "Android") return true
        return !rel.contains('/') && rel in protectedTop
    }

    private fun isSymlink(f: File): Boolean = runCatching { Files.isSymbolicLink(f.toPath()) }.getOrDefault(false)

    fun totals(files: List<FileItem>): Map<FileCategory, Pair<Int, Long>> =
        files.groupBy { it.category }.mapValues { (_, l) -> l.size to l.sumOf { it.size } }

    suspend fun scan(
        root: File,
        findDuplicates: Boolean = true,
        onProgress: (ScanProgress) -> Unit,
    ): ScanResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val rootPath = root.absolutePath
        val files = ArrayList<FileItem>(8192)
        val junk = ArrayList<JunkItem>()
        val stack = ArrayDeque<File>()
        stack.addLast(root)
        var lastReport = 0L

        while (stack.isNotEmpty()) {
            ensureActive()
            val dir = stack.removeLast()
            val rel = dir.absolutePath.removePrefix(rootPath).trimStart('/')
            // هذه المجلدات محمية من النظام في أندرويد 11+
            if (rel == "Android/data" || rel == "Android/obb") continue

            val children = dir.listFiles() ?: continue
            if (children.isEmpty()) {
                if (!isProtectedDir(rel)) {
                    junk.add(
                        JunkItem(
                            FileItem(dir.absolutePath, dir.name, 0L, dir.lastModified(), FileCategory.OTHER, isDir = true),
                            JunkType.EMPTY_FOLDER
                        )
                    )
                }
                continue
            }
            for (c in children) {
                if (isSymlink(c)) continue
                if (c.isDirectory) {
                    stack.addLast(c)
                } else {
                    val item = FileItem(c.absolutePath, c.name, c.length(), c.lastModified(), categoryOf(c.name))
                    files.add(item)
                    junkTypeOf(item)?.let { junk.add(JunkItem(item, it)) }
                }
            }
            val now = System.currentTimeMillis()
            if (now - lastReport > 120) {
                lastReport = now
                onProgress(ScanProgress("جاري فحص الملفات…", files.size, dir.absolutePath))
            }
        }

        val dups = if (findDuplicates) findDuplicates(files, onProgress) else emptyList()

        ScanResult(
            allFiles = files,
            junk = junk,
            duplicates = dups,
            categoryTotals = totals(files),
            durationMs = System.currentTimeMillis() - start,
        )
    }

    private suspend fun findDuplicates(
        files: List<FileItem>,
        onProgress: (ScanProgress) -> Unit,
    ): List<DuplicateGroup> {
        // 1) تجميع حسب الحجم (تجاهل الملفات الأصغر من 1KB والمخفية)
        val sameSizeGroups = files
            .filter { it.size >= 1024 && !it.name.startsWith(".") }
            .groupBy { it.size }
            .values
            .filter { it.size > 1 }
        val total = sameSizeGroups.sumOf { it.size }.coerceAtLeast(1)
        var done = 0
        var lastReport = 0L
        val result = ArrayList<DuplicateGroup>()

        for (sameSize in sameSizeGroups) {
            coroutineContext.ensureActive()
            // 2) بصمة جزئية (أول وآخر 64KB)
            val byPartial = sameSize.groupBy { partialHash(it) }
            for ((pHash, list) in byPartial) {
                if (pHash == null || list.size < 2) continue
                val size = list.first().size
                // 3) بصمة كاملة للملفات الكبيرة فقط (الصغيرة قُرئت كاملة في الخطوة السابقة)
                val byFull: Map<String?, List<FileItem>> =
                    if (size <= 2L * CHUNK) mapOf(pHash to list) else list.groupBy { fullHash(it) }
                for ((h, l) in byFull) {
                    if (h != null && l.size > 1) {
                        result.add(DuplicateGroup(h, size, l.sortedBy { it.modified }))
                    }
                }
            }
            done += sameSize.size
            val now = System.currentTimeMillis()
            if (now - lastReport > 120) {
                lastReport = now
                onProgress(
                    ScanProgress(
                        "جاري البحث عن الملفات المكررة…", done, sameSize.first().path,
                        done.toFloat() / total
                    )
                )
            }
        }
        return result.sortedByDescending { it.wasted }
    }

    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    private fun partialHash(item: FileItem): String? = runCatching {
        val md = MessageDigest.getInstance("MD5")
        RandomAccessFile(item.path, "r").use { raf ->
            val len = raf.length()
            val buf = ByteArray(CHUNK)
            if (len <= 2L * CHUNK) {
                var read: Int
                while (raf.read(buf).also { read = it } > 0) md.update(buf, 0, read)
            } else {
                raf.readFully(buf)
                md.update(buf)
                raf.seek(len - CHUNK)
                raf.readFully(buf)
                md.update(buf)
            }
        }
        hex(md.digest())
    }.getOrNull()

    private suspend fun fullHash(item: FileItem): String? = runCatching {
        val md = MessageDigest.getInstance("MD5")
        FileInputStream(item.path).use { input ->
            val buf = ByteArray(256 * 1024)
            var read: Int
            while (input.read(buf).also { read = it } > 0) {
                coroutineContext.ensureActive()
                md.update(buf, 0, read)
            }
        }
        hex(md.digest())
    }.getOrNull()
}
