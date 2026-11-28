package com.salem.cleaner.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.salem.cleaner.MainViewModel
import com.salem.cleaner.data.AppInfo
import com.salem.cleaner.data.AppSort
import com.salem.cleaner.util.Perms
import com.salem.cleaner.util.daysAgoText
import com.salem.cleaner.util.formatDate
import com.salem.cleaner.util.formatSize

@Suppress("DEPRECATION")
private fun uninstallIntent(pkg: String): Intent =
    Intent(Intent.ACTION_UNINSTALL_PACKAGE, Uri.parse("package:$pkg"))
        .putExtra(Intent.EXTRA_RETURN_RESULT, true)

@Composable
fun AppsScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val visible = remember(vm.apps, vm.showSystemApps, vm.onlyUnused, vm.appSort, vm.appQuery, vm.hasUsage) {
        vm.filterApps()
    }
    var confirmUninstall by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }

    // ===== طابور إلغاء التثبيت: تطبيق تلو الآخر =====
    val queue = remember { mutableStateListOf<String>() }
    var current by remember { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        current?.let { vm.onUninstallResult(it) }
        current = null
        if (queue.isNotEmpty()) queue.removeAt(0)
        if (queue.isEmpty()) vm.onUninstallFinished()
    }
    val head = queue.firstOrNull()
    LaunchedEffect(head, current) {
        if (head != null && current == null) {
            current = head
            runCatching { launcher.launch(uninstallIntent(head)) }.onFailure {
                current = null
                queue.removeAt(0)
                if (queue.isEmpty()) vm.onUninstallFinished()
            }
        }
    }

    val selectedList = vm.apps.filter { it.packageName in vm.selectedApps }
    val selectedSize = selectedList.sumOf { it.totalSize }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = "التطبيقات",
            subtitle = "${visible.size} تطبيق • ${formatSize(visible.sumOf { it.totalSize })}",
        ) {
            IconButton(onClick = {
                val selectable = visible.filterNot { it.isSystem }.map { it.packageName }
                val allSelected = selectable.isNotEmpty() && selectable.all { it in vm.selectedApps }
                vm.setAppsSelected(selectable, !allSelected)
            }) { Icon(Icons.Filled.SelectAll, contentDescription = "تحديد الكل") }
            IconButton(onClick = { vm.loadApps() }) { Icon(Icons.Filled.Refresh, contentDescription = "تحديث") }
        }

        if (!vm.hasUsage) {
            PermissionCard(
                title = "لأحجام دقيقة وآخر استخدام",
                desc = "فعّل «الوصول إلى بيانات الاستخدام» لمنظّف سالم لعرض الحجم الكامل لكل تطبيق ومعرفة التطبيقات غير المستخدمة.",
                button = "فتح الإعدادات",
                onClick = { Perms.openUsageSettings(ctx) },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        OutlinedTextField(
            value = vm.appQuery,
            onValueChange = { vm.appQuery = it },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            placeholder = { Text("بحث بالاسم أو اسم الحزمة") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
        )

        Row(
            Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box {
                AssistChip(
                    onClick = { sortMenu = true },
                    label = { Text("ترتيب: ${vm.appSort.title}") },
                    leadingIcon = { Icon(Icons.Filled.FilterList, null, Modifier.size(18.dp)) },
                )
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    AppSort.entries.forEach { s ->
                        DropdownMenuItem(
                            text = { Text(s.title) },
                            onClick = { vm.appSort = s; sortMenu = false },
                            trailingIcon = { if (s == vm.appSort) Icon(Icons.Filled.Check, null) },
                        )
                    }
                }
            }
            FilterChip(
                selected = vm.onlyUnused,
                onClick = {
                    if (!vm.hasUsage) Perms.openUsageSettings(ctx) else vm.onlyUnused = !vm.onlyUnused
                },
                label = { Text("غير مستخدمة منذ 30 يوماً") },
            )
            FilterChip(
                selected = vm.showSystemApps,
                onClick = { vm.showSystemApps = !vm.showSystemApps },
                label = { Text("إظهار تطبيقات النظام") },
            )
        }

        if (vm.appsLoading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp))

        LazyColumn(Modifier.weight(1f)) {
            items(visible, key = { it.packageName }) { app ->
                AppRow(
                    app = app,
                    selected = app.packageName in vm.selectedApps,
                    showUsage = vm.hasUsage,
                    onToggle = { vm.toggleApp(app.packageName) },
                    onInfo = { Perms.openAppDetails(ctx, app.packageName) },
                )
                HorizontalDivider(Modifier.padding(start = 72.dp))
            }
        }

        if (vm.selectedApps.isNotEmpty()) {
            Surface(tonalElevation = 3.dp, shadowElevation = 8.dp) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "محدد: ${vm.selectedApps.size} • ${formatSize(selectedSize)}",
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { vm.clearAppSelection() }) { Text("إلغاء التحديد") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.backupSelectedApks() }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.Save, null)
                            Spacer(Modifier.width(6.dp))
                            Text("نسخ APK")
                        }
                        Button(
                            onClick = { confirmUninstall = true },
                            enabled = queue.isEmpty(),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.weight(1.4f),
                        ) {
                            Icon(Icons.Filled.Delete, null)
                            Spacer(Modifier.width(6.dp))
                            Text("إلغاء التثبيت")
                        }
                    }
                }
            }
        }
    }

    if (confirmUninstall) {
        ConfirmDialog(
            title = "إلغاء تثبيت ${vm.selectedApps.size} تطبيق",
            text = "سيطلب منك النظام تأكيد إلغاء تثبيت كل تطبيق على حدة. ستُحذف بيانات هذه التطبيقات.",
            confirm = "ابدأ",
            onConfirm = {
                val pkgs = vm.selectedApps.toList()
                vm.beginUninstall(pkgs.size)
                queue.clear()
                queue.addAll(pkgs)
            },
            onDismiss = { confirmUninstall = false },
        )
    }
}

@Composable
private fun AppRow(
    app: AppInfo,
    selected: Boolean,
    showUsage: Boolean,
    onToggle: () -> Unit,
    onInfo: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = !app.isSystem, onClick = onToggle)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = selected, onCheckedChange = { onToggle() }, enabled = !app.isSystem)
        val icon = app.icon
        if (icon != null) {
            Image(icon, contentDescription = null, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)))
        } else {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Android, null) }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(app.label, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                buildString {
                    append(formatSize(app.totalSize))
                    if (app.hasStats && app.cacheBytes > 0) append(" (كاش ${formatSize(app.cacheBytes)})")
                    if (app.versionName.isNotBlank()) append(" • v${app.versionName}")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                when {
                    app.isSystem -> "تطبيق نظام • ${app.packageName}"
                    showUsage -> daysAgoText(app.lastUsed)
                    else -> "مثبت في ${formatDate(app.installTime)}"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onInfo) { Icon(Icons.Filled.Info, contentDescription = "معلومات التطبيق") }
    }
}
