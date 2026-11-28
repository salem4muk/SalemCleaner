package com.salem.cleaner.data

import android.app.usage.StorageStatsManager
import android.app.usage.UsageStats
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.Process
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.salem.cleaner.util.DAY_MS
import com.salem.cleaner.util.Perms
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class AppInfo(
    val packageName: String,
    val label: String,
    val versionName: String,
    val icon: ImageBitmap?,
    val isSystem: Boolean,
    val installTime: Long,
    val updateTime: Long,
    val apkPath: String,
    val apkSize: Long,
    val appBytes: Long,
    val dataBytes: Long,
    val cacheBytes: Long,
    val hasStats: Boolean,
    val lastUsed: Long,
) {
    val totalSize: Long get() = if (hasStats) appBytes + dataBytes + cacheBytes else apkSize
}

enum class AppSort(val title: String) {
    SIZE("الحجم"),
    NAME("الاسم"),
    INSTALL("الأحدث تثبيتاً"),
    LAST_USED("الأقل استخداماً"),
}

object AppsRepository {

    suspend fun loadApps(ctx: Context): List<AppInfo> = withContext(Dispatchers.IO) {
        val pm = ctx.packageManager
        val packages: List<PackageInfo> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(0)
        }

        val usageAllowed = Perms.hasUsage(ctx)
        val ssm = ctx.getSystemService(StorageStatsManager::class.java)
        val now = System.currentTimeMillis()
        val usage: Map<String, UsageStats> = if (usageAllowed) {
            runCatching {
                ctx.getSystemService(UsageStatsManager::class.java)
                    ?.queryAndAggregateUsageStats(now - 365 * DAY_MS, now)
            }.getOrNull() ?: emptyMap()
        } else emptyMap()
        val user = Process.myUserHandle()

        packages.mapNotNull { pi ->
            val ai: ApplicationInfo = pi.applicationInfo ?: return@mapNotNull null
            if (pi.packageName == ctx.packageName) return@mapNotNull null

            val isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val apkFile = File(ai.sourceDir ?: "")
            val stats = if (usageAllowed && ssm != null) {
                runCatching { ssm.queryStatsForPackage(ai.storageUuid, pi.packageName, user) }.getOrNull()
            } else null

            AppInfo(
                packageName = pi.packageName,
                label = runCatching { ai.loadLabel(pm).toString() }.getOrDefault(pi.packageName),
                versionName = pi.versionName ?: "",
                icon = runCatching { ai.loadIcon(pm).toBitmap(96, 96).asImageBitmap() }.getOrNull(),
                isSystem = isSystem,
                installTime = pi.firstInstallTime,
                updateTime = pi.lastUpdateTime,
                apkPath = apkFile.absolutePath,
                apkSize = apkFile.length(),
                appBytes = stats?.appBytes ?: 0L,
                dataBytes = stats?.dataBytes ?: 0L,
                cacheBytes = stats?.cacheBytes ?: 0L,
                hasStats = stats != null,
                lastUsed = usage[pi.packageName]?.lastTimeUsed ?: 0L,
            )
        }
    }

    fun isInstalled(ctx: Context, pkg: String): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ctx.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            ctx.packageManager.getPackageInfo(pkg, 0)
        }
    }.isSuccess

    /** نسخ ملف APK إلى Download/SalemCleaner/APK — يعيد عدد الملفات المنسوخة */
    suspend fun backupApks(apps: List<AppInfo>): Pair<Int, File> = withContext(Dispatchers.IO) {
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "SalemCleaner/APK"
        )
        dir.mkdirs()
        var ok = 0
        for (app in apps) {
            val safe = app.label.replace(Regex("[\\\\/:*?\"<>|]"), "_")
            val target = File(dir, "${safe}_${app.versionName.ifBlank { "v" }}.apk")
            val res = runCatching { File(app.apkPath).copyTo(target, overwrite = true) }
            if (res.isSuccess) ok++
        }
        ok to dir
    }
}
