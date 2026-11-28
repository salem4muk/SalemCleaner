package com.salem.cleaner.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.salem.cleaner.MainViewModel
import com.salem.cleaner.data.FileCategory
import com.salem.cleaner.data.FileItem
import com.salem.cleaner.data.JunkItem
import com.salem.cleaner.data.JunkType
import com.salem.cleaner.data.ScanResult
import com.salem.cleaner.util.displayPath
import com.salem.cleaner.util.formatSize
import com.salem.cleaner.util.openFile

private const val MAX_LIST = 3000

@Composable
fun FilesScreen(vm: MainViewModel) {
    val progress by vm.progress.collectAsState()
    val requestStorage = rememberStoragePermissionRequest { vm.refreshPermissions() }
    var confirmDelete by remember { mutableStateOf(false) }
    val r = vm.result

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = "الملفات",
            subtitle = r?.let { "${it.allFiles.size} ملف • ${formatSize(it.totalSize)}" },
        ) {
            if (!vm.scanning && r != null) {
                IconButton(onClick = { vm.startScan() }) { Icon(Icons.Filled.Refresh, contentDescription = "إعادة الفحص") }
            }
        }

        val p = progress
        if (vm.scanning && p != null) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(p.phase, fontWeight = FontWeight.Bold)
                val f = p.fraction
                if (f != null) LinearProgressIndicator(progress = { f }, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${p.scanned} • ${displayPath(p.current)}",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { vm.cancelScan() }) { Text("إيقاف") }
                }
            }
        }

        if (r == null) {
            if (!vm.scanning) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (!vm.hasStorage) {
                        PermissionCard(
                            title = "صلاحية الوصول إلى الملفات",
                            desc = "امنح التطبيق إذن الوصول إلى جميع الملفات حتى يتمكن من فحص الذاكرة.",
                            button = "منح الصلاحية",
                            onClick = requestStorage,
                        )
                        Spacer(Modifier.size(16.dp))
                    }
                    Text("لم يتم الفحص بعد", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.size(12.dp))
                    Button(onClick = { if (vm.hasStorage) vm.startScan() else requestStorage() }) {
                        Icon(Icons.Filled.Search, null)
                        Spacer(Modifier.width(8.dp))
                        Text("ابدأ الفحص")
                    }
                }
            }
        } else {
            val tabs = listOf(
                "غير مرغوبة (${r.junk.size})",
                "مكررة (${r.duplicates.size})",
                "كبيرة",
                "حسب النوع",
            )
            ScrollableTabRow(selectedTabIndex = vm.filesTab, edgePadding = 8.dp) {
                tabs.forEachIndexed { i, t ->
                    Tab(selected = vm.filesTab == i, onClick = { vm.filesTab = i }, text = { Text(t) })
                }
            }
            Box(Modifier.weight(1f)) {
                when (vm.filesTab) {
                    0 -> JunkTab(vm, r)
                    1 -> DuplicatesTab(vm, r)
                    2 -> LargeTab(vm, r)
                    else -> CategoriesTab(vm, r)
                }
            }
            if (vm.selectedFiles.isNotEmpty()) {
                val size = remember(r, vm.selectedFiles) { r.sizeOf(vm.selectedFiles) }
                SelectionBar(
                    count = vm.selectedFiles.size,
                    size = size,
                    deleting = vm.deleting,
                    onClear = { vm.clearFileSelection() },
                    onDelete = { confirmDelete = true },
                )
                if (confirmDelete) {
                    ConfirmDialog(
                        title = "حذف نهائي",
                        text = "سيتم حذف ${vm.selectedFiles.size} عنصر (${formatSize(size)}) نهائياً ولا يمكن استرجاعها. متابعة؟",
                        confirm = "حذف",
                        onConfirm = { vm.deleteSelected() },
                        onDismiss = { confirmDelete = false },
                    )
                }
            }
        }
    }
}

// ===================== الملفات غير المرغوبة =====================

@Composable
private fun JunkTab(vm: MainViewModel, r: ScanResult) {
    val ctx = LocalContext.current
    val groups: List<Pair<JunkType, List<JunkItem>>> = remember(r) {
        r.junk.groupBy { it.type }.toList().sortedBy { it.first.ordinal }
    }
    var expanded by remember { mutableStateOf(setOf<JunkType>()) }

    if (groups.isEmpty()) {
        EmptyMessage("لا توجد ملفات غير مرغوبة 👍")
        return
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 12.dp)) {
        groups.forEach { (type, list) ->
            item(key = "h_${type.name}") {
                val paths = list.map { it.file.path }
                val allSelected = paths.all { it in vm.selectedFiles }
                val isOpen = type in expanded
                Card(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Row(
                        Modifier
                            .clickable { expanded = if (isOpen) expanded - type else expanded + type }
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = allSelected, onCheckedChange = { vm.setFilesSelected(paths, !allSelected) })
                        Column(Modifier.weight(1f)) {
                            Text(type.title, fontWeight = FontWeight.Bold)
                            Text(
                                "${list.size} عنصر • ${formatSize(list.sumOf { it.file.size })}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(type.desc, style = MaterialTheme.typography.labelSmall)
                        }
                        Icon(if (isOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null)
                    }
                }
            }
            if (type in expanded) {
                items(list.take(MAX_LIST), key = { "j_${it.file.path}" }) { j ->
                    FileRow(
                        item = j.file,
                        selected = j.file.path in vm.selectedFiles,
                        onToggle = { vm.toggleFile(j.file.path) },
                        onOpen = { openFile(ctx, j.file.path) },
                    )
                }
            }
        }
    }
}

// ===================== الملفات المكررة =====================

@Composable
private fun DuplicatesTab(vm: MainViewModel, r: ScanResult) {
    val ctx = LocalContext.current
    if (r.duplicates.isEmpty()) {
        EmptyMessage("لا توجد ملفات مكررة 👍")
        return
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 12.dp)) {
        item(key = "dup_header") {
            Card(
                Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${r.duplicates.size} مجموعة مكررة • يمكن توفير ${formatSize(r.duplicatesWasted)}",
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "التحديد التلقائي يترك نسخة واحدة من كل ملف ويحدد الباقي للحذف.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.selectDuplicates(keepNewest = true) }, modifier = Modifier.weight(1f)) {
                            Text("إبقاء الأحدث")
                        }
                        OutlinedButton(onClick = { vm.selectDuplicates(keepNewest = false) }, modifier = Modifier.weight(1f)) {
                            Text("إبقاء الأقدم")
                        }
                    }
                }
            }
        }
        r.duplicates.forEach { g ->
            item(key = "g_${g.hash}") {
                Text(
                    "${g.files.size} نسخ • ${formatSize(g.size)} للنسخة • هدر ${formatSize(g.wasted)}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 2.dp),
                )
            }
            items(g.files, key = { "d_${it.path}" }) { f ->
                FileRow(
                    item = f,
                    selected = f.path in vm.selectedFiles,
                    onToggle = { vm.toggleFile(f.path) },
                    onOpen = { openFile(ctx, f.path) },
                )
            }
        }
    }
}

// ===================== الملفات الكبيرة =====================

@Composable
private fun LargeTab(vm: MainViewModel, r: ScanResult) {
    val thresholds = listOf(10, 50, 100, 500, 1024)
    val thr = vm.largeThresholdMb.toLong() * 1024 * 1024
    val list = remember(r, thr) { r.allFiles.filter { it.size >= thr }.sortedByDescending { it.size } }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            thresholds.forEach { mb ->
                FilterChip(
                    selected = vm.largeThresholdMb == mb,
                    onClick = { vm.largeThresholdMb = mb },
                    label = { Text(if (mb >= 1024) "+1 GB" else "+$mb MB") },
                )
            }
        }
        FileListWithHeader(vm, list, "${list.size} ملف • ${formatSize(list.sumOf { it.size })}")
    }
}

// ===================== حسب النوع =====================

@Composable
private fun CategoriesTab(vm: MainViewModel, r: ScanResult) {
    var open by remember { mutableStateOf<FileCategory?>(null) }
    BackHandler(enabled = open != null) { open = null }
    val cat = open

    if (cat == null) {
        val total = r.totalSize.coerceAtLeast(1)
        val cats = remember(r) {
            FileCategory.entries.sortedByDescending { r.categoryTotals[it]?.second ?: 0L }
        }
        LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(cats) { c ->
                val (count, size) = r.categoryTotals[c] ?: (0 to 0L)
                Card(onClick = { open = c }, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(categoryIcon(c), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row {
                                Text(c.title, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                Text(formatSize(size), fontWeight = FontWeight.Bold)
                            }
                            LinearProgressIndicator(
                                progress = { size.toFloat() / total },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text("$count ملف", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    } else {
        val list = remember(r, cat) { r.allFiles.filter { it.category == cat }.sortedByDescending { it.size } }
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                IconButton(onClick = { open = null }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                }
                Text(cat.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            FileListWithHeader(vm, list, "${list.size} ملف • ${formatSize(list.sumOf { it.size })} (مرتبة من الأكبر)")
        }
    }
}

@Composable
private fun FileListWithHeader(vm: MainViewModel, list: List<FileItem>, header: String) {
    val ctx = LocalContext.current
    val shown = list.take(MAX_LIST)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(header, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        IconButton(onClick = {
            val paths = shown.map { it.path }
            val all = paths.isNotEmpty() && paths.all { it in vm.selectedFiles }
            vm.setFilesSelected(paths, !all)
        }) { Icon(Icons.Filled.SelectAll, contentDescription = "تحديد الكل") }
    }
    if (shown.isEmpty()) {
        EmptyMessage("لا توجد ملفات")
        return
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 12.dp)) {
        items(shown, key = { it.path }) { f ->
            FileRow(
                item = f,
                selected = f.path in vm.selectedFiles,
                onToggle = { vm.toggleFile(f.path) },
                onOpen = { openFile(ctx, f.path) },
            )
        }
    }
}
