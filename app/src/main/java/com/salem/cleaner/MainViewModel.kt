package com.salem.cleaner

import android.app.ActivityManager
import android.app.Application
import android.media.MediaScannerConnection
import android.os.Environment
import android.os.StatFs
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.salem.cleaner.data.AppInfo
import com.salem.cleaner.data.AppSort
import com.salem.cleaner.data.AppsRepository
import com.salem.cleaner.data.DuplicateGroup
import com.salem.cleaner.data.WaApp
import com.salem.cleaner.data.WaResult
import com.salem.cleaner.data.WhatsAppScanner
import com.salem.cleaner.data.FileScanner
import com.salem.cleaner.data.JunkType
import com.salem.cleaner.data.ScanProgress
import com.salem.cleaner.data.ScanResult
import com.salem.cleaner.util.DAY_MS
import com.salem.cleaner.util.Perms
import com.salem.cleaner.util.formatSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class SpaceInfo(val total: Long, val free: Long) {
    val used: Long get() = (total - free).coerceAtLeast(0)
    val fraction: Float get() = if (total > 0) used.toFloat() / total else 0f
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val ctx: Application get() = getApplication()

    // ===== عام =====
    var mainTab by mutableIntStateOf(0)
    var filesTab by mutableIntStateOf(0)
    var message by mutableStateOf<String?>(null)

    var hasStorage by mutableStateOf(false); private set
    var hasUsage by mutableStateOf(false); private set
    var storage by mutableStateOf(SpaceInfo(0, 0)); private set
    var ram by mutableStateOf(SpaceInfo(0, 0)); private set

    // ===== التطبيقات =====
    var apps by mutableStateOf<List<AppInfo>>(emptyList()); private set
    var appsLoading by mutableStateOf(false); private set
    var selectedApps by mutableStateOf<Set<String>>(emptySet()); private set
    var showSystemApps by mutableStateOf(false)
    var onlyUnused by mutableStateOf(false)
    var appSort by mutableStateOf(AppSort.SIZE)
    var appQuery by mutableStateOf("")
    private var uninstallOk = 0
    private var uninstallTotal = 0

    // ===== الملفات =====
    var scanning by mutableStateOf(false); private set
    private val _progress = MutableStateFlow<ScanProgress?>(null)
    val progress: StateFlow<ScanProgress?> = _progress
    var result by mutableStateOf<ScanResult?>(null); private set
    var selectedFiles by mutableStateOf<Set<String>>(emptySet()); private set
    var largeThresholdMb by mutableIntStateOf(50)
    var deleting by mutableStateOf(false); private set
    private var scanJob: Job? = null

    // ===== واتساب =====
    var waApp by mutableStateOf(WaApp.WHATSAPP)
    var waAvailable by mutableStateOf<List<WaApp>>(emptyList()); private set
    var waResult by mutableStateOf<WaResult?>(null); private set
    var waScanning by mutableStateOf(false); private set
    private val _waProgress = MutableStateFlow<ScanProgress?>(null)
    val waProgress: StateFlow<ScanProgress?> = _waProgress
    var waSelected by mutableStateOf<Set<String>>(emptySet()); private set
    private var waJob: Job? = null

    init {
        refreshPermissions()
        refreshDeviceInfo()
        loadApps()
    }

    fun onResume() {
        val hadUsage = hasUsage
        refreshPermissions()
        refreshDeviceInfo()
        if (hasUsage && !hadUsage) loadApps()
    }

    fun refreshPermissions() {
        hasStorage = Perms.hasStorage(ctx)
        hasUsage = Perms.hasUsage(ctx)
        if (hasStorage) refreshWaAvailable()
    }

    fun refreshDeviceInfo() {
        runCatching {
            val st = StatFs(Environment.getExternalStorageDirectory().path)
            storage = SpaceInfo(st.totalBytes, st.availableBytes)
        }
        runCatching {
            val am = ctx.getSystemService(ActivityManager::class.java) ?: return@runCatching
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            ram = SpaceInfo(mi.totalMem, mi.availMem)
        }
    }

    // ===================== التطبيقات =====================

    fun loadApps() {
        if (appsLoading) return
        appsLoading = true
        viewModelScope.launch {
            val list = runCatching { AppsRepository.loadApps(ctx) }.getOrElse { emptyList() }
            apps = list
            val existing = list.map { it.packageName }.toSet()
            selectedApps = selectedApps.filter { it in existing }.toSet()
            appsLoading = false
        }
    }

    fun filterApps(): List<AppInfo> {
        val q = appQuery.trim().lowercase()
        val cutoff = System.currentTimeMillis() - 30 * DAY_MS
        var list = apps.filter { showSystemApps || !it.isSystem }
        if (onlyUnused && hasUsage) list = list.filter { !it.isSystem && it.lastUsed < cutoff }
        if (q.isNotEmpty()) {
            list = list.filter { it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
        }
        return when (appSort) {
            AppSort.SIZE -> list.sortedByDescending { it.totalSize }
            AppSort.NAME -> list.sortedBy { it.label.lowercase() }
            AppSort.INSTALL -> list.sortedByDescending { it.installTime }
            AppSort.LAST_USED -> list.sortedBy { it.lastUsed }
        }
    }

    val unusedAppsCount: Int
        get() {
            if (!hasUsage) return 0
            val cutoff = System.currentTimeMillis() - 30 * DAY_MS
            return apps.count { !it.isSystem && it.lastUsed < cutoff }
        }

    fun toggleApp(pkg: String) {
        selectedApps = if (pkg in selectedApps) selectedApps - pkg else selectedApps + pkg
    }

    fun setAppsSelected(pkgs: Collection<String>, selected: Boolean) {
        selectedApps = if (selected) selectedApps + pkgs else selectedApps - pkgs.toSet()
    }

    fun clearAppSelection() {
        selectedApps = emptySet()
    }

    fun beginUninstall(count: Int) {
        uninstallOk = 0
        uninstallTotal = count
    }

    fun onUninstallResult(pkg: String) {
        if (!AppsRepository.isInstalled(ctx, pkg)) {
            uninstallOk++
            selectedApps = selectedApps - pkg
            apps = apps.filterNot { it.packageName == pkg }
        }
    }

    fun onUninstallFinished() {
        message = "تم إلغاء تثبيت $uninstallOk من $uninstallTotal تطبيق"
        loadApps()
        refreshDeviceInfo()
    }

    fun backupSelectedApks() {
        if (!hasStorage) {
            message = "امنح صلاحية الوصول إلى الملفات أولاً لحفظ ملفات APK"
            return
        }
        val chosen = apps.filter { it.packageName in selectedApps }
        if (chosen.isEmpty()) return
        viewModelScope.launch {
            val (ok, _) = AppsRepository.backupApks(chosen)
            message = "تم حفظ $ok ملف APK في Download/SalemCleaner/APK"
        }
    }

    // ===================== الملفات =====================

    fun startScan() {
        if (!hasStorage) {
            message = "يجب منح صلاحية الوصول إلى جميع الملفات أولاً"
            return
        }
        if (scanning) return
        scanning = true
        selectedFiles = emptySet()
        _progress.value = ScanProgress("بدء الفحص…", 0, "")
        scanJob = viewModelScope.launch {
            try {
                val r = FileScanner.scan(Environment.getExternalStorageDirectory()) { _progress.value = it }
                result = r
                message = "اكتمل الفحص: ${r.allFiles.size} ملف خلال ${r.durationMs / 1000} ثانية"
            } catch (e: CancellationException) {
                message = "تم إيقاف الفحص"
                throw e
            } catch (e: Exception) {
                message = "حدث خطأ أثناء الفحص: ${e.message}"
            } finally {
                scanning = false
                _progress.value = null
            }
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
    }

    fun toggleFile(path: String) {
        selectedFiles = if (path in selectedFiles) selectedFiles - path else selectedFiles + path
    }

    fun setFilesSelected(paths: Collection<String>, selected: Boolean) {
        selectedFiles = if (selected) selectedFiles + paths else selectedFiles - paths.toSet()
    }

    fun clearFileSelection() {
        selectedFiles = emptySet()
    }

    /** تحديد كل النسخ المكررة مع إبقاء نسخة واحدة (الأحدث أو الأقدم) في كل مجموعة */
    fun selectDuplicates(keepNewest: Boolean) {
        val r = result ?: return
        selectedFiles = selectedFiles + pickDuplicates(r.duplicates, keepNewest)
    }

    private fun pickDuplicates(groups: List<DuplicateGroup>, keepNewest: Boolean): List<String> =
        groups.flatMap { g ->
            val keep = if (keepNewest) g.files.maxByOrNull { it.modified } else g.files.minByOrNull { it.modified }
            g.files.filter { it.path != keep?.path }.map { it.path }
        }

    // ===================== واتساب =====================

    fun refreshWaAvailable() {
        waAvailable = WhatsAppScanner.available()
        if (waApp !in waAvailable && waAvailable.isNotEmpty()) waApp = waAvailable.first()
    }

    fun scanWhatsApp(app: WaApp = waApp) {
        if (!hasStorage) {
            message = "يجب منح صلاحية الوصول إلى جميع الملفات أولاً"
            return
        }
        waJob?.cancel()
        waApp = app
        waScanning = true
        waSelected = emptySet()
        _waProgress.value = ScanProgress("جاري فحص ${app.title}…", 0, "")
        waJob = viewModelScope.launch {
            try {
                waResult = WhatsAppScanner.scan(app) { _waProgress.value = it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = "حدث خطأ أثناء فحص واتساب: ${e.message}"
            } finally {
                waScanning = false
                _waProgress.value = null
            }
        }
    }

    fun toggleWa(path: String) {
        waSelected = if (path in waSelected) waSelected - path else waSelected + path
    }

    fun setWaSelected(paths: Collection<String>, selected: Boolean) {
        waSelected = if (selected) waSelected + paths else waSelected - paths.toSet()
    }

    fun clearWaSelection() {
        waSelected = emptySet()
    }

    fun selectWaDuplicates(keepNewest: Boolean) {
        val r = waResult ?: return
        waSelected = waSelected + pickDuplicates(r.duplicates, keepNewest)
    }

    fun deleteWaSelected() = deletePaths(waSelected)

    /** أهداف التنظيف السريع: كل الملفات غير المرغوبة عدا ملفات APK */
    fun quickCleanTargets(): List<String> =
        result?.junk?.filter { it.type != JunkType.APK }?.map { it.file.path } ?: emptyList()

    fun deleteSelected() = deletePaths(selectedFiles)

    fun deletePaths(paths: Collection<String>) {
        if (paths.isEmpty() || deleting) return
        deleting = true
        val list = paths.toList()
        viewModelScope.launch {
            val (deleted, freed) = withContext(Dispatchers.IO) {
                val done = HashSet<String>()
                var bytes = 0L
                for (p in list) {
                    val f = File(p)
                    val len = if (f.isFile) f.length() else 0L
                    val ok = if (f.isDirectory) {
                        f.listFiles()?.isEmpty() == true && f.delete()
                    } else {
                        f.delete()
                    }
                    if (ok || !f.exists()) {
                        done += p
                        bytes += len
                    }
                }
                done to bytes
            }
            if (deleted.isNotEmpty()) {
                runCatching { MediaScannerConnection.scanFile(ctx, deleted.toTypedArray(), null, null) }
            }
            result = result?.without(deleted)
            selectedFiles = selectedFiles - deleted
            waResult = waResult?.without(deleted)
            waSelected = waSelected - deleted
            val failed = list.size - deleted.size
            message = buildString {
                append("تم حذف ${deleted.size} عنصر وتوفير ${formatSize(freed)}")
                if (failed > 0) append(" • تعذر حذف $failed")
            }
            deleting = false
            refreshDeviceInfo()
        }
    }
}
