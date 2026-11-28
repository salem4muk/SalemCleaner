package com.salem.cleaner.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.salem.cleaner.MainViewModel
import com.salem.cleaner.util.Perms
import com.salem.cleaner.util.displayPath
import com.salem.cleaner.util.formatSize

@Composable
fun DashboardScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val progress by vm.progress.collectAsState()
    val requestStorage = rememberStoragePermissionRequest { vm.refreshPermissions() }
    var confirmQuick by remember { mutableStateOf(false) }
    val r = vm.result

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column {
                Text("منظّف سالم", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("تصفية الجوال وتنظيمه", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        if (!vm.hasStorage) {
            item {
                PermissionCard(
                    title = "صلاحية الوصول إلى الملفات",
                    desc = "يحتاج التطبيق إذن «الوصول إلى جميع الملفات» لفحص الذاكرة وإيجاد الملفات الكبيرة والمكررة وحذفها.",
                    button = "منح الصلاحية",
                    onClick = requestStorage,
                )
            }
        }
        if (!vm.hasUsage) {
            item {
                PermissionCard(
                    title = "صلاحية إحصاءات الاستخدام (اختياري)",
                    desc = "لعرض الحجم الحقيقي لكل تطبيق (مع البيانات والكاش) ومعرفة التطبيقات التي لم تستخدمها منذ مدة.",
                    button = "فتح الإعدادات",
                    onClick = { Perms.openUsageSettings(ctx) },
                )
            }
        }

        // ===== بطاقة التخزين والذاكرة =====
        item {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    UsageRing(vm.storage.fraction)
                    Spacer(Modifier.width(16.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Storage, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("مساحة التخزين", fontWeight = FontWeight.Bold)
                        }
                        Text("المستخدم: ${formatSize(vm.storage.used)}")
                        Text("المتاح: ${formatSize(vm.storage.free)}", color = MaterialTheme.colorScheme.primary)
                        Text("الإجمالي: ${formatSize(vm.storage.total)}", style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(6.dp))
                        Text("الذاكرة العشوائية RAM", fontWeight = FontWeight.Bold)
                        LinearProgressIndicator(
                            progress = { vm.ram.fraction },
                            modifier = Modifier.width(150.dp),
                        )
                        Text(
                            "${formatSize(vm.ram.used)} / ${formatSize(vm.ram.total)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        // ===== بطاقة الفحص =====
        item {
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val p = progress
                    if (vm.scanning && p != null) {
                        Text(p.phase, fontWeight = FontWeight.Bold)
                        val f = p.fraction
                        if (f != null) {
                            LinearProgressIndicator(progress = { f }, modifier = Modifier.fillMaxWidth())
                        } else {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                        Text("${p.scanned} ملف", style = MaterialTheme.typography.bodySmall)
                        Text(
                            displayPath(p.current),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        OutlinedButton(onClick = { vm.cancelScan() }) { Text("إيقاف الفحص") }
                    } else {
                        Text(
                            if (r == null) "افحص الجوال لإيجاد الملفات غير المرغوبة والمكررة والكبيرة"
                            else "آخر فحص: ${r.allFiles.size} ملف بحجم ${formatSize(r.totalSize)}",
                        )
                        Button(onClick = {
                            if (vm.hasStorage) vm.startScan() else requestStorage()
                        }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Filled.Search, null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (r == null) "فحص شامل للجوال" else "إعادة الفحص")
                        }
                    }
                }
            }
        }

        // ===== نتائج الفحص =====
        if (r != null) {
            item {
                val thr = vm.largeThresholdMb.toLong() * 1024 * 1024
                val large = remember(r, thr) { r.allFiles.filter { it.size >= thr } }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SummaryTile(
                            Icons.Filled.DeleteSweep, "غير مرغوبة", formatSize(r.junkSize),
                            "${r.junk.size} عنصر", Modifier.weight(1f)
                        ) { vm.filesTab = 0; vm.mainTab = 2 }
                        SummaryTile(
                            Icons.Filled.ContentCopy, "مكررة", formatSize(r.duplicatesWasted),
                            "${r.duplicates.size} مجموعة", Modifier.weight(1f)
                        ) { vm.filesTab = 1; vm.mainTab = 2 }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SummaryTile(
                            Icons.Filled.Storage, "كبيرة (+${vm.largeThresholdMb}MB)",
                            formatSize(large.sumOf { it.size }), "${large.size} ملف", Modifier.weight(1f)
                        ) { vm.filesTab = 2; vm.mainTab = 2 }
                        SummaryTile(
                            Icons.Filled.Folder, "حسب النوع", formatSize(r.totalSize),
                            "${r.allFiles.size} ملف", Modifier.weight(1f)
                        ) { vm.filesTab = 3; vm.mainTab = 2 }
                    }
                }
            }

            item {
                val targets = remember(r) { vm.quickCleanTargets() }
                val size = remember(r) { r.sizeOf(targets) }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("تنظيف سريع", fontWeight = FontWeight.Bold)
                        }
                        Text(
                            "يحذف الملفات المؤقتة والمجلدات والملفات الفارغة وسلة المحذوفات (${targets.size} عنصر • ${formatSize(size)}). ملفات APK لا تُحذف هنا — راجعها من صفحة الملفات.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Button(
                            onClick = { confirmQuick = true },
                            enabled = targets.isNotEmpty() && !vm.deleting,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("تنظيف الآن") }
                    }
                }
                if (confirmQuick) {
                    ConfirmDialog(
                        title = "تنظيف سريع",
                        text = "سيتم حذف ${targets.size} عنصر (${formatSize(size)}). هل تريد المتابعة؟",
                        confirm = "حذف",
                        onConfirm = { vm.deletePaths(targets) },
                        onDismiss = { confirmQuick = false },
                    )
                }
            }
        }

        // ===== التطبيقات =====
        item {
            val userApps = vm.apps.count { !it.isSystem }
            SummaryTile(
                Icons.Filled.Apps, "التطبيقات",
                "$userApps تطبيق مثبت",
                if (vm.hasUsage) "${vm.unusedAppsCount} لم تُستخدم منذ 30 يوماً" else "اضغط لإدارة وإلغاء تثبيت التطبيقات",
                Modifier.fillMaxWidth()
            ) { vm.mainTab = 1 }
        }

        // ===== واتساب =====
        if (vm.waAvailable.isNotEmpty()) {
            item {
                val wa = vm.waResult
                SummaryTile(
                    Icons.Filled.Forum, "منظّف واتساب",
                    if (wa != null) formatSize(wa.totalSize) else "صور، فيديو، صوتيات، نسخ احتياطية",
                    if (wa != null) "${wa.totalCount} ملف • مكرر ${formatSize(wa.duplicatesWasted)}" else "اضغط لفحص وسائط واتساب",
                    Modifier.fillMaxWidth()
                ) { vm.mainTab = 3 }
            }
        }
    }
}

@Composable
private fun SummaryTile(
    icon: ImageVector,
    title: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Card(onClick = onClick, modifier = modifier) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(sub, style = MaterialTheme.typography.bodySmall)
        }
    }
}
