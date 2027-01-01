package com.brickstudy.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.brickstudy.app.ai.AiRegistry
import com.brickstudy.app.ai.SummaryRequest
import com.brickstudy.app.data.AppDatabase
import com.brickstudy.app.data.ImageStore
import com.brickstudy.app.data.Mistake
import com.brickstudy.app.data.Prefs
import com.brickstudy.app.data.imageNames
import com.brickstudy.app.review.Scheduler
import com.brickstudy.app.ui.theme.CheckGreen
import com.brickstudy.app.ui.theme.PenBlue
import com.brickstudy.app.ui.theme.RedPen
import com.brickstudy.app.ui.theme.StarGold
import com.brickstudy.app.ui.theme.StarGoldBg
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class MistakeSort(val key: String, val label: String) {
    DUE("DUE", "到期优先"),
    STARRED("STARRED", "星标优先"),
    NEWEST("NEWEST", "最新录入"),
    LEAST_REVIEWED("LEAST_REVIEWED", "复习最少");

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key } ?: DUE
    }
}

// ==================== 错题本列表 ====================

@Composable
fun MistakeListScreen(nav: NavHostController) {
    val ctx = LocalContext.current
    val db = remember { AppDatabase.get(ctx) }
    val prefs = remember { Prefs(ctx) }
    val resumeTick = rememberResumeTick()
    val now = remember(resumeTick) { System.currentTimeMillis() }

    val all by remember { db.mistakes().observeAll() }.collectAsState(initial = emptyList())
    val folders by remember { db.mistakes().folders() }.collectAsState(initial = emptyList())
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    var choosing by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<Long>()) }
    var moving by remember { mutableStateOf(false) }
    var confirmBatchDelete by remember { mutableStateOf(false) }

    val subjects = remember(resumeTick) { listOf("全部") + prefs.subjects }
    var subject by rememberSaveable { mutableStateOf("全部") }
    var state by rememberSaveable { mutableStateOf("待复习") }
    var starredOnly by rememberSaveable { mutableStateOf(false) }
    var sort by remember { mutableStateOf(MistakeSort.of(prefs.mistakeSort)) }
    var sortMenu by remember { mutableStateOf(false) }

    val since = now - 7L * 86_400_000L
    val logs by remember(since) { db.mistakes().weeklyLogs(since) }.collectAsState(initial = emptyList())
    val hard = remember(logs) { logs.filter { it.rating <= 1 }.map { it.mistakeId }.toSet() }
    var search by rememberSaveable { mutableStateOf("") }
    var week by remember { mutableStateOf(false) }
    var selectedTopic by remember { mutableStateOf<String?>(null) }

    fun topicLabel(m: Mistake) = m.topic.ifBlank { "未标知识点" }

    val folderCounts = remember(all) { all.groupingBy { it.folder }.eachCount() }
    val contents = remember(all, folder) { all.filter { folder == null || it.folder == folder } }
    val starredCount = remember(contents) { contents.count { it.starred } }
    val weekly = remember(contents, subject, since, hard) {
        contents.filter { (subject == "全部" || it.subject == subject) && (it.createdAt >= since || it.id in hard) }
    }

    val shown = remember(contents, week, selectedTopic, weekly, search, subject, state, starredOnly, sort) {
        val q = search.trim()
        val base = if (week && selectedTopic != null) weekly.filter { topicLabel(it) == selectedTopic } else contents
        val filtered = base
            .filter { m ->
                q.isEmpty() || listOf(m.question, m.topic, m.reasonNote, m.keyPoints, m.aiSummary, m.subject, m.folder)
                    .any { field -> field.contains(q, ignoreCase = true) }
            }
            .filter { subject == "全部" || it.subject == subject }
            .filter { !starredOnly || it.starred }
            .filter {
                when (state) {
                    "待复习" -> !it.mastered && it.inReview
                    "已掌握" -> it.mastered
                    else -> true
                }
            }
        when (sort) {
            MistakeSort.DUE -> filtered.sortedWith(
                compareBy<Mistake> { it.mastered }
                    .thenBy { it.nextReviewAt ?: Long.MAX_VALUE }
                    .thenByDescending { it.starred }
            )
            MistakeSort.STARRED -> filtered.sortedWith(
                compareByDescending<Mistake> { it.starred }.thenByDescending { it.createdAt }
            )
            MistakeSort.NEWEST -> filtered.sortedByDescending { it.createdAt }
            MistakeSort.LEAST_REVIEWED -> filtered.sortedWith(
                compareBy<Mistake> { it.reviewCount }.thenByDescending { it.starred }.thenByDescending { it.createdAt }
            )
        }
    }

    val dueToday = remember(shown, now) {
        shown.count { !it.mastered && it.inReview && (it.nextReviewAt ?: Long.MAX_VALUE) <= now }
    }
    val hasActiveFilters = folder != null || subject != "全部" || starredOnly || search.isNotBlank() || selectedTopic != null

    if (moving) {
        AlertDialog(
            onDismissRequest = { moving = false },
            title = { Text("移动到文件夹") },
            text = {
                FolderPicker(db, folders, null, browse = false, counts = folderCounts) { destination ->
                    val ids = selected.toList()
                    moving = false
                    scope.launch {
                        db.mistakes().moveToFolder(ids, destination.orEmpty())
                        selected = emptySet()
                        choosing = false
                    }
                }
            },
            confirmButton = { TextButton(onClick = { moving = false }) { Text("取消") } },
        )
    }

    if (confirmBatchDelete) {
        AlertDialog(
            onDismissRequest = { confirmBatchDelete = false },
            title = { Text("删除选中的 ${selected.size} 道错题？") },
            text = { Text("对应的照片和复习记录也会一起删除，操作不可撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    val ids = selected.toList()
                    val imgsToRemove = all.filter { it.id in selected }.flatMap { it.imageNames() }
                    confirmBatchDelete = false
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            db.mistakes().deleteBatchWithLogs(ids)
                            ImageStore.delete(ctx, imgsToRemove)
                        }
                        selected = emptySet()
                        choosing = false
                    }
                }) { Text("确认删除", color = RedPen) }
            },
            dismissButton = { TextButton(onClick = { confirmBatchDelete = false }) { Text("取消") } },
        )
    }

    Screen(
        title = "错题本",
        subtitle = "共 ${all.size} 题 · 星标 ${all.count { it.starred }} 题",
        isTab = true,
        actions = {
            if (all.any { it.starred }) {
                TextButton(onClick = { nav.navigate("review?mode=starred") }) {
                    Icon(AppIcons.StarFilled, null, tint = StarGold, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("星标专练", color = StarGold, fontSize = 13.sp)
                }
            }
        },
        fab = {
            if (!choosing) {
                ExtendedFloatingActionButton(
                    onClick = {
                        nav.currentBackStackEntry?.savedStateHandle?.set("newFolder", folder.orEmpty())
                        nav.navigate("edit")
                    },
                    icon = { Icon(Icons.Filled.Add, null) },
                    text = { Text("拍错题") },
                    containerColor = RedPen,
                    contentColor = Color.White,
                )
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        // 搜索框
                        OutlinedTextField(
                            value = search,
                            onValueChange = { search = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            trailingIcon = {
                                if (search.isNotEmpty()) {
                                    IconButton(onClick = { search = "" }) {
                                        Icon(Icons.Filled.Clear, contentDescription = "清空")
                                    }
                                }
                            },
                            placeholder = { Text("搜索题干、知识点、错因或要点") },
                        )

                        // 工具行：文件夹 + 排序 + 周报 + 批量整理
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FolderPicker(db, folders, folder, browse = true, counts = folderCounts) {
                                folder = it
                                selectedTopic = null
                                selected = emptySet()
                            }

                            Box {
                                OutlinedButton(
                                    onClick = { sortMenu = true },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                ) {
                                    Icon(AppIcons.Sort, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(sort.label, fontSize = 13.sp)
                                }
                                DropdownMenu(sortMenu, { sortMenu = false }) {
                                    MistakeSort.entries.forEach { s ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    (if (s == sort) "✓ " else "") + s.label,
                                                    fontWeight = if (s == sort) FontWeight.SemiBold else FontWeight.Normal,
                                                )
                                            },
                                            onClick = {
                                                sort = s
                                                prefs.mistakeSort = s.key
                                                sortMenu = false
                                            },
                                        )
                                    }
                                }
                            }

                            FilterChip(
                                selected = week,
                                onClick = { week = !week; if (!week) selectedTopic = null },
                                label = { Text("7天薄弱点", fontSize = 12.5.sp) },
                            )

                            FilterChip(
                                selected = choosing,
                                onClick = { choosing = !choosing; selected = emptySet() },
                                label = { Text(if (choosing) "退出整理" else "批量整理", fontSize = 12.5.sp) },
                            )
                        }

                        // 近 7 天薄弱知识点卡片
                        if (week) {
                            SurfaceCard(padding = 12.dp) {
                                Text("近 7 天薄弱知识点", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Gap(6.dp)
                                if (weekly.isEmpty()) {
                                    Text(
                                        "近七天没有新错题或复习困难记录，继续保持。",
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else {
                                    val grouped = weekly.groupBy(::topicLabel).entries
                                        .sortedByDescending { e -> e.value.count { it.id in hard } * 10 + e.value.size }
                                    val maxRows = grouped.maxOf { it.value.size }.coerceAtLeast(1)
                                    grouped.take(8).forEach { (topic, rows) ->
                                        val isPicked = selectedTopic == topic
                                        val hardCnt = rows.count { it.id in hard }
                                        val newCnt = rows.count { it.createdAt >= since }
                                        Row(
                                            Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (isPicked) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                                .clickable {
                                                    selectedTopic = if (isPicked) null else topic
                                                    state = "全部"
                                                }
                                                .padding(horizontal = 8.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                (if (isPicked) "✓ " else "") + topic,
                                                modifier = Modifier.weight(1f),
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                "新增 $newCnt · 困难 $hardCnt",
                                                fontSize = 12.sp,
                                                color = if (hardCnt > 0) RedPen else MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Box(
                                            Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                                .height(4.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                        ) {
                                            Box(
                                                Modifier
                                                    .fillMaxWidth(rows.size.toFloat() / maxRows)
                                                    .height(4.dp)
                                                    .background(if (hardCnt > 0) RedPen else PenBlue)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 科目筛选
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            subjects.forEach { s ->
                                FilterChip(
                                    selected = s == subject,
                                    onClick = { subject = s },
                                    label = { Text(s, fontSize = 13.sp) },
                                )
                            }
                        }

                        // 状态 + 星标筛选
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            listOf("待复习", "已掌握", "全部").forEach { st ->
                                FilterChip(
                                    selected = state == st,
                                    onClick = { state = st },
                                    label = { Text(st, fontSize = 13.sp) },
                                )
                            }
                            FilterChip(
                                selected = starredOnly,
                                onClick = { starredOnly = !starredOnly },
                                leadingIcon = {
                                    Icon(
                                        if (starredOnly) AppIcons.StarFilled else AppIcons.StarOutline,
                                        contentDescription = null,
                                        tint = StarGold,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                label = { Text("仅星标 ($starredCount)", fontSize = 13.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = StarGoldBg,
                                    selectedLabelColor = StarGold,
                                ),
                            )
                        }

                        // 结果统计条
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "共 ${shown.size} 题" + if (state == "待复习" && dueToday > 0) " · 今天到期 $dueToday 题" else "",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.5.sp,
                                modifier = Modifier.weight(1f),
                            )
                            if (hasActiveFilters) {
                                Text(
                                    "重置筛选",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontSize = 12.5.sp,
                                    modifier = Modifier.clickable {
                                        folder = null
                                        subject = "全部"
                                        starredOnly = false
                                        search = ""
                                        selectedTopic = null
                                    },
                                )
                            }
                        }
                    }
                }

                if (shown.isEmpty()) {
                    item {
                        SurfaceCard(padding = 24.dp) {
                            Text(
                                if (starredOnly) "还没有星标错题"
                                else if (hasActiveFilters) "当前筛选条件下没有错题"
                                else "这里还没有错题",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Gap(6.dp)
                            Text(
                                if (starredOnly) "点击任意错题右侧的星标图标，即可把高频考点、压轴题或顽固错题收藏进来。"
                                else if (hasActiveFilters) "试试切换科目、文件夹或清空搜索关键词。"
                                else "订正完一道题，就点右下角拍下来放进来，让遗忘曲线帮你定期巩固。",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (hasActiveFilters) {
                                Gap(10.dp)
                                OutlinedButton(onClick = {
                                    folder = null; subject = "全部"; starredOnly = false; search = ""; selectedTopic = null
                                }) { Text("查看全部错题") }
                            }
                        }
                    }
                }

                items(shown, key = { it.id }) { m ->
                    fun toggleSelect() {
                        selected = if (m.id in selected) selected - m.id else selected + m.id
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (choosing) {
                            Checkbox(m.id in selected, { toggleSelect() })
                        }
                        MistakeRow(
                            m = m,
                            modifier = Modifier.weight(1f),
                            onToggleStar = if (choosing) null else {
                                { scope.launch { db.mistakes().setStarred(m.id, !m.starred) } }
                            },
                            onClick = { if (choosing) toggleSelect() else nav.navigate("detail/${m.id}") },
                        )
                    }
                }
                item { Spacer(Modifier.height(88.dp)) }
            }

            // 底部批量操作条
            if (choosing) {
                val selectedItems = shown.filter { it.id in selected }
                val allStarred = selectedItems.isNotEmpty() && selectedItems.all { it.starred }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TextButton(onClick = {
                        selected = if (selected.size == shown.size) emptySet() else shown.map { it.id }.toSet()
                    }) {
                        Text(if (selected.size == shown.size && shown.isNotEmpty()) "取消全选" else "全选(${shown.size})", fontSize = 12.5.sp)
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        enabled = selected.isNotEmpty(),
                        onClick = {
                            val ids = selected.toList()
                            scope.launch {
                                db.mistakes().setStarredBatch(ids, !allStarred)
                                selected = emptySet()
                                choosing = false
                            }
                        },
                    ) {
                        Text(if (allStarred) "取消星标" else "★ 标星", color = StarGold, fontSize = 12.5.sp)
                    }
                    TextButton(enabled = selected.isNotEmpty(), onClick = { moving = true }) {
                        Text("移动(${selected.size})", fontSize = 12.5.sp)
                    }
                    TextButton(enabled = selected.isNotEmpty(), onClick = { confirmBatchDelete = true }) {
                        Text("删除", color = RedPen, fontSize = 12.5.sp)
                    }
                }
            }
        }
    }
}

// ==================== 录入 / 编辑 ====================

@Composable
fun MistakeEditScreen(nav: NavHostController, id: Long, presetCareless: Boolean) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { AppDatabase.get(ctx) }
    val prefs = remember { Prefs(ctx) }

    var loaded by remember { mutableStateOf<Mistake?>(null) }
    val folders by remember { db.mistakes().folders() }.collectAsState(initial = emptyList())
    var folder by remember {
        mutableStateOf(
            if (id > 0) "" else nav.previousBackStackEntry?.savedStateHandle?.get<String>("newFolder").orEmpty()
        )
    }
    val images = remember { mutableStateListOf<String>() }
    val removed = remember { mutableStateListOf<String>() }
    var subject by remember { mutableStateOf(prefs.subjects.firstOrNull() ?: "数学") }
    var reasonType by remember { mutableStateOf(Prefs.REASON_TYPES.first()) }
    var reasonNote by remember { mutableStateOf("") }
    var careless by remember { mutableStateOf(presetCareless) }
    var carelessType by remember { mutableStateOf(Prefs.CARELESS_TYPES.first()) }
    var keyPoints by remember { mutableStateOf("") }
    var aiSummary by remember { mutableStateOf("") }
    var topic by remember { mutableStateOf("") }
    var question by remember { mutableStateOf("") }
    var inReview by remember { mutableStateOf(true) }
    var starred by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var cameraFile by remember { mutableStateOf<File?>(null) }

    LaunchedEffect(id) {
        if (id > 0) db.mistakes().get(id)?.let { m ->
            loaded = m
            images.clear(); images.addAll(m.imageNames())
            subject = m.subject; reasonType = m.reasonType; reasonNote = m.reasonNote
            careless = m.careless; carelessType = m.carelessType.ifBlank { Prefs.CARELESS_TYPES.first() }
            keyPoints = m.keyPoints; aiSummary = m.aiSummary; inReview = m.inReview
            topic = m.topic; question = m.question; folder = m.folder; starred = m.starred
        }
    }

    fun importUris(uris: List<Uri>) {
        scope.launch {
            busy = true
            val names = withContext(Dispatchers.IO) { uris.mapNotNull { ImageStore.import(ctx, it) } }
            images.addAll(names)
            if (names.size < uris.size) error = "有 ${uris.size - names.size} 张图片导入失败"
            busy = false
        }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = cameraFile
        if (ok && f != null) importUris(listOf(Uri.fromFile(f)))
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(6)) { uris ->
        if (uris.isNotEmpty()) importUris(uris)
    }

    Screen(
        title = if (id > 0) "编辑错题" else if (presetCareless) "记一笔低级错误" else "录入错题",
        onBack = { nav.popBackStack() },
        actions = {
            StarButton(starred = starred, onClick = { starred = !starred })
        },
    ) { pad ->
        Column(
            Modifier
                .padding(pad)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 照片卡片
            SurfaceCard {
                Text("题目照片（建议订正后再拍）", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                if (images.isNotEmpty() || busy) {
                    Gap(10.dp)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        images.forEach { name ->
                            Box {
                                MistakeImage(name, Modifier.size(110.dp).clip(RoundedCornerShape(10.dp)))
                                Box(
                                    Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(4.dp)
                                        .size(26.dp)
                                        .background(Color(0xA6000000), CircleShape)
                                        .clickable { images.remove(name); removed.add(name) },
                                    contentAlignment = Alignment.Center,
                                ) { Text("×", color = Color.White, fontSize = 15.sp) }
                            }
                        }
                        if (busy) Box(Modifier.size(110.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    }
                }
                Gap(10.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = {
                        val (uri, f) = ImageStore.newCameraUri(ctx)
                        cameraFile = f
                        runCatching { camera.launch(uri) }.onFailure { error = "打不开相机：自习中请把相机加入白名单" }
                    }) { Text("拍照") }
                    OutlinedButton(onClick = {
                        gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) { Text("从相册选") }
                }
                if (id <= 0 && images.size == 1) {
                    Gap(8.dp)
                    PageImport(images.single(), subject, folder, prefs, db) { nav.popBackStack() }
                }
            }

            // 科目与归档卡片
            SurfaceCard {
                Text("科目与归档", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Gap(8.dp)
                ChoiceChips(prefs.subjects, subject) { subject = it }
                Gap(10.dp)
                FolderPicker(db, folders, folder, browse = false) { folder = it.orEmpty() }
                Gap(10.dp)
                OutlinedTextField(
                    topic, { topic = it }, Modifier.fillMaxWidth(),
                    singleLine = true, shape = RoundedCornerShape(12.dp),
                    label = { Text("知识点（可选，用于薄弱点周报）") },
                )
                Gap(8.dp)
                OutlinedTextField(
                    question, { question = it }, Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    label = { Text("题干摘要（可选，方便搜索）") },
                    maxLines = 3,
                )
            }

            // 错因卡片
            SurfaceCard {
                Text("错因分析", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Gap(8.dp)
                ChoiceChips(Prefs.REASON_TYPES, reasonType) { reasonType = it }
                Gap(8.dp)
                OutlinedTextField(
                    reasonNote, { reasonNote = it }, Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    label = { Text("具体错在哪（用自己的话写）") },
                    minLines = 2,
                )
                Gap(12.dp)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("这是低级错误", fontWeight = FontWeight.Medium, fontSize = 14.5.sp)
                        Text(
                            "会进入低级错误专栏，开始自习前提醒你",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(careless, { careless = it })
                }
                if (careless) {
                    Gap(8.dp)
                    ChoiceChips(Prefs.CARELESS_TYPES, carelessType) { carelessType = it }
                }
            }

            // 要点与 AI 卡片
            SurfaceCard {
                Text("要点总结", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Gap(8.dp)
                OutlinedTextField(
                    keyPoints, { keyPoints = it }, Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    label = { Text("考点、易错点、下次的提醒") },
                    minLines = 3,
                )
                Gap(10.dp)
                val ai = AiRegistry.provider
                OutlinedButton(
                    enabled = ai.available && images.isNotEmpty() && !busy,
                    onClick = {
                        scope.launch {
                            busy = true
                            val r = ai.summarize(
                                SummaryRequest(images.map { ImageStore.file(ctx, it) }, subject, reasonType, reasonNote, careless)
                            )
                            r.onSuccess { aiSummary = it }.onFailure { error = it.message ?: "AI 总结失败" }
                            busy = false
                        }
                    },
                ) { Text(if (busy) "正在分析…" else if (ai.available) "AI 识图提炼要点" else "请在设置中填写 AI 密钥") }
                if (aiSummary.isNotBlank()) {
                    Gap(8.dp)
                    Text("AI 提炼：$aiSummary", fontSize = 13.5.sp, lineHeight = 20.sp)
                }
            }

            // 星标与复习设置
            SurfaceCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("设为星标重点题", fontWeight = FontWeight.Medium, fontSize = 14.5.sp)
                        Text(
                            "高亮展示，支持在错题本筛选和星标专练",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(starred, { starred = it })
                }
                Gap(10.dp)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("加入遗忘曲线复习", fontWeight = FontWeight.Medium, fontSize = 14.5.sp)
                        Text(
                            "自动按记忆周期安排复习提醒",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(inReview, { inReview = it })
                }
            }

            if (error.isNotEmpty()) {
                Text(error, color = RedPen, fontSize = 13.5.sp)
            }

            Button(
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(14.dp),
                enabled = !busy,
                onClick = {
                    if (images.isEmpty() && !careless && question.isBlank() && reasonNote.isBlank()) {
                        error = "至少拍一张照片，或填写题干/错因说明"
                    } else scope.launch {
                        val base = loaded
                        val algo = prefs.algorithm
                        withContext(Dispatchers.IO) {
                            if (base == null) {
                                val m = Mistake(
                                    folder = folder, topic = topic.trim(), question = question.trim(),
                                    subject = subject, images = images.joinToString("|"),
                                    reasonType = reasonType, reasonNote = reasonNote.trim(),
                                    careless = careless, carelessType = if (careless) carelessType else "",
                                    keyPoints = keyPoints.trim(), aiSummary = aiSummary,
                                    inReview = inReview, starred = starred,
                                )
                                db.mistakes().insert(Scheduler.initial(m, algo))
                            } else {
                                var m = base.copy(
                                    folder = folder, topic = topic.trim(), question = question.trim(),
                                    subject = subject, images = images.joinToString("|"),
                                    reasonType = reasonType, reasonNote = reasonNote.trim(),
                                    careless = careless, carelessType = if (careless) carelessType else "",
                                    keyPoints = keyPoints.trim(), aiSummary = aiSummary,
                                    inReview = inReview, starred = starred,
                                )
                                if (base.inReview != inReview) m = Scheduler.recompute(m, algo)
                                db.mistakes().update(m)
                            }
                            ImageStore.delete(ctx, removed.toList())
                        }
                        nav.popBackStack()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = RedPen),
            ) { Text("保存错题", fontSize = 15.sp, fontWeight = FontWeight.Medium) }
            Gap(28.dp)
        }
    }
}

// ==================== 详情 ====================

@Composable
fun MistakeDetailScreen(nav: NavHostController, id: Long) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { AppDatabase.get(ctx) }
    val m by remember { db.mistakes().observe(id) }.collectAsState(initial = null)
    val logs by remember { db.mistakes().observeLogs(id) }.collectAsState(initial = emptyList())
    var viewing by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    val cur = m
    Screen(
        title = cur?.subject ?: "错题详情",
        subtitle = cur?.let { "录入于 ${fmtDate(it.createdAt)}" },
        onBack = { nav.popBackStack() },
        actions = {
            if (cur != null) {
                StarButton(
                    starred = cur.starred,
                    onClick = { scope.launch { db.mistakes().setStarred(cur.id, !cur.starred) } },
                )
            }
            IconButton(onClick = { nav.navigate("edit?id=$id") }) { Icon(Icons.Filled.Edit, "编辑") }
            IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "删除") }
        },
    ) { pad ->
        if (cur == null) return@Screen
        val imgs = cur.imageNames()
        Column(
            Modifier
                .padding(pad)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 元数据标签行
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TagPill(cur.subject, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                if (cur.starred) TagPill("★ 星标重点", StarGoldBg, StarGold)
                if (cur.mastered) TagPill("✓ 已掌握", MaterialTheme.colorScheme.tertiaryContainer, CheckGreen)
                if (cur.careless) TagPill("低级错误 · ${cur.carelessType}", MaterialTheme.colorScheme.secondaryContainer, RedPen)
                if (cur.folder.isNotBlank()) TagPill("文件夹 · ${cur.folder}")
                if (cur.topic.isNotBlank()) TagPill("知识点 · ${cur.topic}")
            }

            // 题目照片
            if (imgs.isNotEmpty()) {
                imgs.forEachIndexed { idx, name ->
                    Box {
                        MistakeImage(
                            name,
                            crop = false,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 420.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                                .clickable { viewing = name },
                        )
                        if (imgs.size > 1) {
                            Text(
                                "${idx + 1} / ${imgs.size}",
                                color = Color.White,
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0x99000000))
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }

            // 题干 & 错因卡片
            SurfaceCard {
                Text("错因：${cur.reasonType}", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                if (cur.reasonNote.isNotBlank()) {
                    Gap(6.dp)
                    Text(cur.reasonNote, fontSize = 14.5.sp, lineHeight = 22.sp)
                }
                if (cur.question.isNotBlank()) {
                    Gap(12.dp)
                    Text("题干摘要", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Gap(4.dp)
                    Text(cur.question, fontSize = 14.sp, lineHeight = 22.sp)
                }
            }

            // 要点与 AI 卡片
            if (cur.keyPoints.isNotBlank() || cur.aiSummary.isNotBlank()) {
                SurfaceCard {
                    if (cur.keyPoints.isNotBlank()) {
                        Text("要点总结", fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
                        Gap(6.dp)
                        Text(cur.keyPoints, fontSize = 14.5.sp, lineHeight = 22.sp)
                    }
                    if (cur.aiSummary.isNotBlank()) {
                        if (cur.keyPoints.isNotBlank()) Gap(12.dp)
                        Text("AI 提炼要点", fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp, color = PenBlue)
                        Gap(6.dp)
                        Text(cur.aiSummary, fontSize = 14.sp, lineHeight = 22.sp)
                    }
                }
            }

            // 同类变式
            SurfaceCard {
                Text("举一反三", fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
                Gap(6.dp)
                VariantExercise(cur)
            }

            // 复习进度与记录
            SurfaceCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("复习状态", fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp, modifier = Modifier.weight(1f))
                    Text(
                        "已复习 ${cur.reviewCount} 次",
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Gap(6.dp)
                Text(
                    Scheduler.describe(cur),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (cur.mastered) CheckGreen else MaterialTheme.colorScheme.onSurface,
                )
                cur.nextReviewAt?.let {
                    if (!cur.mastered) {
                        Text(
                            "下次计划：${fmtDate(it)}",
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
                if (logs.isNotEmpty()) {
                    Gap(10.dp)
                    val ratingColors = listOf(RedPen, Color(0xFFB7791F), PenBlue, CheckGreen)
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        logs.take(10).forEach { log ->
                            val c = ratingColors.getOrElse(log.rating) { PenBlue }
                            TagPill(
                                text = "${fmtDate(log.reviewedAt)} ${Scheduler.RATING_LABELS.getOrElse(log.rating) { "" }}",
                                containerColor = c.copy(alpha = 0.14f),
                                contentColor = c,
                            )
                        }
                    }
                }
            }

            Button(
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (cur.mastered) MaterialTheme.colorScheme.surfaceVariant else CheckGreen,
                    contentColor = if (cur.mastered) MaterialTheme.colorScheme.onSurface else Color.White,
                ),
                onClick = {
                    scope.launch {
                        val algo = Prefs(ctx).algorithm
                        val next = if (cur.mastered) Scheduler.recompute(
                            cur.copy(mastered = false, masteredAt = null), algo
                        ) else cur.copy(mastered = true, masteredAt = System.currentTimeMillis(), nextReviewAt = null)
                        db.mistakes().update(next)
                    }
                },
            ) { Text(if (cur.mastered) "取消已掌握，重新加入复习" else "✓ 已经掌握，不再推送", fontSize = 15.sp) }
            Gap(28.dp)
        }
    }

    viewing?.let { ImageViewer(it) { viewing = null } }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除这道错题？") },
            text = { Text("照片和复习记录会一起删除，不能恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    val target = cur
                    scope.launch {
                        if (target != null) {
                            withContext(Dispatchers.IO) {
                                db.mistakes().deleteWithLogs(target.id)
                                ImageStore.delete(ctx, target.imageNames())
                            }
                        }
                        nav.popBackStack()
                    }
                }) { Text("删除", color = RedPen) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
        )
    }
}
