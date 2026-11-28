package com.salem.cleaner.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Cached
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DonutLarge
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Gif
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.salem.cleaner.MainViewModel
import com.salem.cleaner.data.DuplicateGroup
import com.salem.cleaner.data.FileCategory
import com.salem.cleaner.data.FileItem
import com.salem.cleaner.data.WaCategory
import com.salem.cleaner.data.WaResult
import com.salem.cleaner.data.isSent
import com.salem.cleaner.util.DAY_MS
import com.salem.cleaner.util.displayPath
import com.salem.cleaner.util.formatSize
import com.salem.cleaner.util.openFile
import java.io.File

private const val DUP_KEY = "__dup__"

fun waIcon(c: WaCategory): ImageVector = when (c) {
    WaCategory.IMAGES -> Icons.Filled.Image
    WaCategory.VIDEO -> Icons.Filled.Movie
    WaCategory.VOICE -> Icons.Filled.Mic
    WaCategory.AUDIO -> Icons.Filled.MusicNote
    WaCategory.DOCUMENTS -> Icons.Filled.Description
    WaCategory.GIFS -> Icons.Filled.Gif
    WaCategory.VIDEO_NOTES -> Icons.Filled.Videocam
    WaCategory.STICKERS -> Icons.Filled.EmojiEmotions
    WaCategory.STATUSES -> Icons.Filled.DonutLarge
    WaCategory.PROFILE -> Icons.Filled.AccountCircle
    WaCategory.CACHE -> Icons.Filled.Cached
    WaCategory.OLD_BACKUPS -> Icons.Filled.Backup
}

@Composable
fun WhatsAppScreen(vm: MainViewModel) {
    val progress by vm.waProgress.collectAsState()
    val requestStorage = rememberStoragePermissionRequest { vm.refreshPermissions() }
    var openKey by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val r = vm.waResult

    LaunchedEffect(vm.hasStorage) {
        if (vm.hasStorage) {
            vm.refreshWaAvailable()
            if (vm.waResult == null && !vm.waScanning && vm.waAvailable.isNotEmpty()) vm.scanWhatsApp()
        }
    }
    BackHandler(enabled = openKey != null) { openKey = null }

    val openCat = WaCategory.entries.firstOrNull { it.name == openKey }

    Column(Modifier.fillMaxSize()) {
        if (openKey == null) {
            ScreenHeader(
                title = "منظّف واتساب",
                subtitle = r?.let { "${it.app.title} • ${it.totalCount} ملف • ${formatSize(it.totalSize)}" },
            ) {
                if (!vm.waScanning && vm.hasStorage) {
                    IconButton(onClick = { vm.refreshWaAvailable(); vm.scanWhatsApp() }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "إعادة الفحص")
                    }
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
                IconButton(onClick = { openKey = null }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                }
                Text(
                    openCat?.title ?: "الوسائط المكررة",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        val p = progress
        if (vm.waScanning && p != null) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Text(p.phase, fontWeight = FontWeight.Bold)
                val f = p.fraction
                if (f != null) LinearProgressIndicator(progress = { f }, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(
                    "${p.scanned} • ${displayPath(p.current)}",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Box(Modifier.weight(1f)) {
            when {
                !vm.hasStorage -> Column(Modifier.padding(16.dp)) {
                    PermissionCard(
                        title = "صلاحية الوصول إلى الملفات",
                        desc = "يحتاج منظّف واتساب إذن «الوصول إلى جميع الملفات» لقراءة وسائط واتساب وحذفها.",
                        button = "منح الصلاحية",
                        onClick = requestStorage,
                    )
                }
                vm.waAvailable.isEmpty() && !vm.waScanning ->
                    EmptyMessage("لم يتم العثور على مجلد واتساب أو واتساب أعمال في هذا الجوال")
                r == null -> EmptyMessage(if (vm.waScanning) "جاري الفحص…" else "اضغط زر التحديث لبدء الفحص")
                openKey == DUP_KEY -> WaDuplicates(vm, r)
                openCat != null -> WaCategoryDetail(vm, r, openCat)
                else -> WaOverview(vm, r) { openKey = it }
            }
        }

        if (vm.waSelected.isNotEmpty() && r != null) {
            val size = remember(r, vm.waSelected) { r.sizeOf(vm.waSelected) }
            SelectionBar(
                count = vm.waSelected.size,
                size = size,
                deleting = vm.deleting,
                onClear = { vm.clearWaSelection() },
                onDelete = { confirmDelete = true },
            )
            if (confirmDelete) {
                ConfirmDialog(
                    title = "حذف من واتساب",
                    text = "سيتم حذف ${vm.waSelected.size} ملف (${formatSize(size)}) نهائياً من الجوال. ستبقى الرسائل في المحادثات لكن الوسائط المحذوفة لن تفتح. متابعة؟",
                    confirm = "حذف",
                    onConfirm = { vm.deleteWaSelected() },
                    onDismiss = { confirmDelete = false },
                )
            }
        }
    }
}

@Composable
private fun WaOverview(vm: MainViewModel, r: WaResult, onOpen: (String) -> Unit) {
    val cats = remember(r) {
        WaCategory.entries
            .filter { it != WaCategory.OLD_BACKUPS && r.files(it).isNotEmpty() }
            .sortedByDescending { r.sizeOf(it) }
    }
    val backups = r.files(WaCategory.OLD_BACKUPS)
    val total = r.totalSize.coerceAtLeast(1)

    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (vm.waAvailable.size > 1) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    vm.waAvailable.forEach { app ->
                        FilterChip(
                            selected = r.app == app,
                            onClick = { if (r.app != app) vm.scanWhatsApp(app) },
                            label = { Text(app.title) },
                            leadingIcon = { Icon(Icons.Filled.Forum, null, Modifier.size(18.dp)) },
                        )
                    }
                }
            }
        }

        if (backups.isNotEmpty()) {
            item {
                HighlightCard(
                    icon = Icons.Filled.Backup,
                    title = "النسخ الاحتياطية القديمة",
                    value = formatSize(backups.sumOf { it.size }),
                    sub = "${backups.size} نسخة يومية قديمة — النسخة الحالية لن تُحذف",
                ) { onOpen(WaCategory.OLD_BACKUPS.name) }
            }
        }
        if (r.duplicates.isNotEmpty()) {
            item {
                HighlightCard(
                    icon = Icons.Filled.ContentCopy,
                    title = "وسائط مكررة",
                    value = formatSize(r.duplicatesWasted),
                    sub = "${r.duplicates.size} ملف وصلك أكثر من مرة (رسائل معاد توجيهها)",
                ) { onOpen(DUP_KEY) }
            }
        }

        items(cats, key = { it.name }) { c ->
            val files = r.files(c)
            val size = r.sizeOf(c)
            Card(onClick = { onOpen(c.name) }, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(waIcon(c), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row {
                            Text(c.title, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text(formatSize(size), fontWeight = FontWeight.Bold)
                        }
                        LinearProgressIndicator(progress = { size.toFloat() / total }, modifier = Modifier.fillMaxWidth())
                        Text("${files.size} ملف • ${c.desc}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        if (cats.isEmpty() && backups.isEmpty()) {
            item { EmptyMessage("لا توجد وسائط في ${r.app.title}") }
        }
    }
}

@Composable
private fun HighlightCard(icon: ImageVector, title: String, value: String, sub: String, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(32.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold)
                Text(sub, style = MaterialTheme.typography.bodySmall)
            }
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun WaCategoryDetail(vm: MainViewModel, r: WaResult, cat: WaCategory) {
    val ctx = LocalContext.current
    var direction by remember(cat) { mutableIntStateOf(0) } // 0 الكل، 1 المستلمة، 2 المرسلة
    var ageDays by remember(cat) { mutableIntStateOf(0) }
    var sort by remember(cat) { mutableIntStateOf(0) }       // 0 الأكبر، 1 الأقدم، 2 الأحدث

    val list = remember(r, cat, direction, ageDays, sort) {
        val cutoff = System.currentTimeMillis() - ageDays * DAY_MS
        r.files(cat)
            .filter {
                when (direction) {
                    1 -> !it.isSent()
                    2 -> it.isSent()
                    else -> true
                }
            }
            .filter { ageDays == 0 || it.modified < cutoff }
            .let { l ->
                when (sort) {
                    1 -> l.sortedBy { it.modified }
                    2 -> l.sortedByDescending { it.modified }
                    else -> l.sortedByDescending { it.size }
                }
            }
    }

    Column(Modifier.fillMaxSize()) {
        if (cat == WaCategory.OLD_BACKUPS) {
            Text(
                "هذه نسخ يومية قديمة من محادثاتك. واتساب يحتفظ بالنسخة الحالية (msgstore.db) وهي غير معروضة هنا ولن تُحذف. احذف القديمة بأمان، لكن أبقِ نسخة حديثة إن كنت تعتمد على النسخ المحلي.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        val chipsScroll = rememberScrollState()
        Row(
            Modifier
                .horizontalScroll(chipsScroll)
                .padding(horizontal = 12.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (cat.hasSent) {
                listOf("الكل", "المستلمة", "المرسلة").forEachIndexed { i, t ->
                    FilterChip(selected = direction == i, onClick = { direction = i }, label = { Text(t) })
                }
                Spacer(Modifier.width(6.dp))
            }
            listOf(0 to "أي تاريخ", 30 to "+شهر", 90 to "+3 أشهر", 180 to "+6 أشهر", 365 to "+سنة").forEach { (d, t) ->
                FilterChip(selected = ageDays == d, onClick = { ageDays = d }, label = { Text(t) })
            }
        }
        Row(
            Modifier.padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf("الأكبر", "الأقدم", "الأحدث").forEachIndexed { i, t ->
                FilterChip(selected = sort == i, onClick = { sort = i }, label = { Text(t) })
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "${list.size} ملف • ${formatSize(list.sumOf { it.size })}",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = {
                val paths = list.map { it.path }
                val all = paths.isNotEmpty() && paths.all { it in vm.waSelected }
                vm.setWaSelected(paths, !all)
            }) { Icon(Icons.Filled.SelectAll, contentDescription = "تحديد الكل") }
        }

        if (list.isEmpty()) {
            EmptyMessage("لا توجد ملفات مطابقة")
        } else if (cat.grid) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(108.dp),
                contentPadding = PaddingValues(6.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(list, key = { it.path }) { f ->
                    MediaGridItem(
                        item = f,
                        selected = f.path in vm.waSelected,
                        onToggle = { vm.toggleWa(f.path) },
                        onOpen = { openFile(ctx, f.path) },
                    )
                }
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 12.dp)) {
                items(list, key = { it.path }) { f ->
                    FileRow(
                        item = f,
                        selected = f.path in vm.waSelected,
                        onToggle = { vm.toggleWa(f.path) },
                        onOpen = { openFile(ctx, f.path) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaGridItem(item: FileItem, selected: Boolean, onToggle: () -> Unit, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    val isVisual = item.category == FileCategory.IMAGE || item.category == FileCategory.VIDEO
    Box(
        Modifier
            .padding(3.dp)
            .aspectRatio(1f)
            .clip(shape)
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .then(
                if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape) else Modifier
            )
            .combinedClickable(onClick = onToggle, onLongClick = onOpen),
    ) {
        if (isVisual) {
            AsyncImage(
                model = File(item.path),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                categoryIcon(item.category),
                contentDescription = null,
                modifier = Modifier
                    .size(36.dp)
                    .align(Alignment.Center),
            )
        }
        if (item.category == FileCategory.VIDEO) {
            Icon(
                Icons.Filled.PlayCircle,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .size(30.dp)
                    .align(Alignment.Center),
            )
        }
        if (selected) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.30f))
            )
        }
        Icon(
            Icons.Filled.CheckCircle,
            contentDescription = null,
            tint = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.6f),
            modifier = Modifier
                .padding(4.dp)
                .size(22.dp)
                .align(Alignment.TopStart)
                .background(if (selected) Color.White else Color.Black.copy(alpha = 0.25f), CircleShape),
        )
        Text(
            formatSize(item.size),
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(4.dp)
                .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                .padding(horizontal = 5.dp, vertical = 1.dp),
        )
    }
}

@Composable
private fun WaDuplicates(vm: MainViewModel, r: WaResult) {
    val ctx = LocalContext.current
    if (r.duplicates.isEmpty()) {
        EmptyMessage("لا توجد وسائط مكررة 👍")
        return
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 12.dp)) {
        item(key = "wa_dup_header") {
            Card(
                Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${r.duplicates.size} ملف مكرر • يمكن توفير ${formatSize(r.duplicatesWasted)}",
                        fontWeight = FontWeight.Bold,
                    )
                    Text("التحديد التلقائي يترك نسخة واحدة من كل ملف.", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.selectWaDuplicates(true) }, modifier = Modifier.weight(1f)) {
                            Text("إبقاء الأحدث")
                        }
                        OutlinedButton(onClick = { vm.selectWaDuplicates(false) }, modifier = Modifier.weight(1f)) {
                            Text("إبقاء الأقدم")
                        }
                    }
                }
            }
        }
        r.duplicates.forEach { g: DuplicateGroup ->
            item(key = "wg_${g.hash}") {
                Text(
                    "${g.files.size} نسخ • ${formatSize(g.size)} للنسخة",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 2.dp),
                )
            }
            items(g.files, key = { "wd_${it.path}" }) { f ->
                FileRow(
                    item = f,
                    selected = f.path in vm.waSelected,
                    onToggle = { vm.toggleWa(f.path) },
                    onOpen = { openFile(ctx, f.path) },
                )
            }
        }
    }
}
