package com.brickstudy.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.brickstudy.app.ai.AiRegistry
import com.brickstudy.app.ai.VisionProvider
import com.brickstudy.app.ai.SummaryRequest
import com.brickstudy.app.data.AppDatabase
import com.brickstudy.app.data.ImageStore
import com.brickstudy.app.data.Mistake
import com.brickstudy.app.data.Prefs
import com.brickstudy.app.data.imageNames
import com.brickstudy.app.review.Scheduler
import com.brickstudy.app.ui.theme.CheckGreen
import com.brickstudy.app.ui.theme.RedPen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// ==================== 错题本列表 ====================

@Composable
fun MistakeListScreen(nav: NavHostController) {
    val ctx = LocalContext.current
    val db = remember { AppDatabase.get(ctx) }
    val all by remember { db.mistakes().observeAll() }.collectAsState(initial = emptyList())
    val folders by remember { db.mistakes().folders() }.collectAsState(initial = emptyList())
    var folder by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var choosing by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<Long>()) }
    var moving by remember { mutableStateOf(false) }
    val subjects = remember { listOf("全部") + Prefs(ctx).subjects }
    var subject by remember { mutableStateOf("全部") }
    var state by remember { mutableStateOf("待复习") }
    val now = remember { System.currentTimeMillis() }
    val since = now - 7L * 86400000
    val logs by remember(since) { db.mistakes().weeklyLogs(since) }.collectAsState(initial = emptyList())
    val hard = logs.filter { it.rating <= 1 }.map { it.mistakeId }.toSet()
    var search by remember { mutableStateOf("") }
    var week by remember { mutableStateOf(false) }
    var selectedTopic by remember { mutableStateOf<String?>(null) }
    fun label(m: Mistake) = m.topic.ifBlank { "未标知识点" }
    val contents = all.filter { folder == null || it.folder == folder }
    val weekly = contents.filter { (subject == "全部" || it.subject == subject) && (it.createdAt >= since || it.id in hard) }

    val shown = (if (week && selectedTopic != null) weekly.filter { label(it) == selectedTopic } else contents)
        .filter { listOf(it.question,it.topic,it.reasonNote,it.keyPoints,it.aiSummary).any { field -> field.contains(search.trim(), true) } }
        .filter { subject == "全部" || it.subject == subject }.filter {
        when (state) {
            "待复习" -> !it.mastered && it.inReview
            "已掌握" -> it.mastered
            else -> true
        }
    }.let { list ->
        if (state == "待复习") list.sortedBy { it.nextReviewAt ?: Long.MAX_VALUE } else list
    }

    if (moving) AlertDialog(onDismissRequest = { moving = false }, title = { Text("移到哪个文件夹？") },
        text = { FolderPicker(db, folders, null, false) { destination ->
            val ids = selected.toList()
            moving = false
            scope.launch {
                db.mistakes().moveToFolder(ids, destination.orEmpty())
                selected = emptySet(); choosing = false
            }
        } }, confirmButton = { TextButton(onClick = { moving = false }) { Text("取消") } })
    Screen(
        title = "错题本",
        isTab = true,
        fab = {
            ExtendedFloatingActionButton(
                onClick = { nav.currentBackStackEntry?.savedStateHandle?.set("newFolder", folder.orEmpty()); nav.navigate("edit") },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("拍错题") },
                containerColor = RedPen, contentColor = Color.White,
            )
        }
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad).fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FolderPicker(db, folders, folder, true) {
                    folder = it; state = "全部"; subject = "全部"; search = ""; selectedTopic = null; selected = emptySet()
                }
                TextButton(onClick = { choosing = !choosing; selected = emptySet() }) { Text(if (choosing) "取消选择" else "批量整理") }
                if (choosing) {
                    TextButton(onClick = { selected = shown.map { it.id }.toSet() }) { Text("全选当前结果") }
                    TextButton(enabled = selected.isNotEmpty(), onClick = { moving = true }) { Text("移动选中的 ${selected.size} 题") }
                }
                OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), label = { Text("搜索题干、知识点或笔记") })
                TextButton(onClick = { week = !week; selectedTopic = null }) { Text(if (week) "收起周报" else "查看近七天薄弱点") }
                if (week) {
                    if (weekly.isEmpty()) Text("近七天没有新错题或困难复习记录")
                    weekly.groupBy(::label).entries.sortedByDescending { e -> e.value.count { it.id in hard } }.forEach { (topic, rows) ->
                        TextButton(onClick = { selectedTopic = if (selectedTopic == topic) null else topic; state = "全部"; search = "" }) {
                            Text("${if (selectedTopic == topic) "✓ " else ""}$topic · 新增 ${rows.count { it.createdAt >= since }} · 复习仍困难 ${rows.count { it.id in hard }}")
                        }
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    ChoiceChips(subjects, subject) { subject = it }
                }
                Gap(4.dp)
                ChoiceChips(listOf("待复习", "已掌握", "全部"), state) { state = it }
                val dueToday = shown.count { !it.mastered && (it.nextReviewAt ?: Long.MAX_VALUE) <= now }
                Text(
                    "共 ${shown.size} 题" + if (state == "待复习") "，今天到期 $dueToday 题" else "",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
            }
            if (shown.isEmpty()) {
                item {
                    Text(
                        "这里还没有错题。订正完一道题，就拍下来放进来。",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 40.dp)
                    )
                }
            }
            items(shown, key = { it.id }) { m ->
                fun toggle() { selected = if (m.id in selected) selected - m.id else selected + m.id }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (choosing) androidx.compose.material3.Checkbox(m.id in selected, { toggle() })
                    MistakeRow(m) { if (choosing) toggle() else nav.navigate("detail/${m.id}") }
                }
            }
            item { Spacer(Modifier.height(88.dp)) }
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
    var folder by remember { mutableStateOf(if (id > 0) "" else nav.previousBackStackEntry?.savedStateHandle?.get<String>("newFolder").orEmpty()) }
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
            topic = m.topic; question = m.question
            folder = m.folder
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
        if (ok && f != null) {
            importUris(listOf(Uri.fromFile(f)))
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(6)) { uris ->
        if (uris.isNotEmpty()) importUris(uris)
    }

    Screen(title = if (id > 0) "编辑错题" else if (presetCareless) "记一笔低级错误" else "录入错题",
        onBack = { nav.popBackStack() }) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            SectionTitle("照片（订正后再拍）")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                images.forEach { name ->
                    Box {
                        MistakeImage(name, Modifier.size(110.dp).clip(RoundedCornerShape(10.dp)))
                        Box(
                            Modifier.align(Alignment.TopEnd).padding(4.dp).size(26.dp)
                                .background(Color(0x99000000), CircleShape)
                                .clickable { images.remove(name); removed.add(name) },
                            contentAlignment = Alignment.Center
                        ) { Text("×", color = Color.White) }
                    }
                }
                if (busy) Box(Modifier.size(110.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            Gap(8.dp)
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

            SectionTitle("科目")
            ChoiceChips(prefs.subjects, subject) { subject = it }

            SectionTitle("错因")
            ChoiceChips(Prefs.REASON_TYPES, reasonType) { reasonType = it }
            Gap(8.dp)
            OutlinedTextField(
                reasonNote, { reasonNote = it }, Modifier.fillMaxWidth(),
                label = { Text("具体错在哪（自己的话）") }, minLines = 2,
            )

            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("这是低级错误", fontWeight = FontWeight.Medium)
                    Text("会进入低级错误专栏，开始自习前提醒你", fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(careless, { careless = it })
            }
            if (careless) {
                Gap(8.dp)
                ChoiceChips(Prefs.CARELESS_TYPES, carelessType) { carelessType = it }
            }

            SectionTitle("要点总结")
            OutlinedTextField(
                keyPoints, { keyPoints = it }, Modifier.fillMaxWidth(),
                label = { Text("考点、易错点、下次的提醒") }, minLines = 3,
            )
            Gap(8.dp)
            val ai = AiRegistry.provider
            FolderPicker(db, folders, folder, false) { folder = it.orEmpty() }
            OutlinedTextField(topic, { topic = it }, Modifier.fillMaxWidth(), label = { Text("知识点（用于周报）") })
            OutlinedTextField(question, { question = it }, Modifier.fillMaxWidth(), label = { Text("题干（可搜索）") })
            if (id <= 0 && images.size == 1) PageImport(images.single(), subject, folder, prefs, db) { nav.popBackStack() }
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
                }
            ) { Text(if (busy) "正在分析…" else if (ai.available) "发送题图并分析错因" else "请在设置中填写 AI 密钥") }
            if (aiSummary.isNotBlank()) {
                Text("AI：$aiSummary", fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
            }

            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("加入遗忘曲线复习", Modifier.weight(1f), fontWeight = FontWeight.Medium)
                Switch(inReview, { inReview = it })
            }

            if (error.isNotEmpty()) Text(error, color = RedPen, modifier = Modifier.padding(top = 12.dp))

            Gap(20.dp)
            Button(
                modifier = Modifier.fillMaxWidth().height(50.dp),
                enabled = !busy,
                onClick = {
                    if (images.isEmpty() && !careless) {
                        error = "至少拍一张照片（低级错误可以不拍）"
                    } else scope.launch {
                        val base = loaded
                        val algo = prefs.algorithm
                        withContext(Dispatchers.IO) {
                            if (base == null) {
                                val m = Mistake(
                                    folder = folder, topic = topic.trim(), question = question.trim(), subject = subject, images = images.joinToString("|"),
                                    reasonType = reasonType, reasonNote = reasonNote.trim(),
                                    careless = careless, carelessType = if (careless) carelessType else "",
                                    keyPoints = keyPoints.trim(), aiSummary = aiSummary, inReview = inReview,
                                )
                                db.mistakes().insert(Scheduler.initial(m, algo))
                            } else {
                                var m = base.copy(
                                    folder = folder, topic = topic.trim(), question = question.trim(),
                                    subject = subject, images = images.joinToString("|"),
                                    reasonType = reasonType, reasonNote = reasonNote.trim(),
                                    careless = careless, carelessType = if (careless) carelessType else "",
                                    keyPoints = keyPoints.trim(), aiSummary = aiSummary, inReview = inReview,
                                )
                                if (base.inReview != inReview) m = Scheduler.recompute(m, algo)
                                db.mistakes().update(m)
                            }
                            ImageStore.delete(ctx, removed.toList())
                        }
                        nav.popBackStack()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = RedPen)
            ) { Text("保存") }
            Gap(32.dp)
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
        title = cur?.subject ?: "错题",
        onBack = { nav.popBackStack() },
        actions = {
            IconButton(onClick = { nav.navigate("edit?id=$id") }) { Icon(Icons.Filled.Edit, "编辑") }
            IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "删除") }
        }
    ) { pad ->
        if (cur == null) return@Screen
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            cur.imageNames().forEach { name ->
                MistakeImage(
                    name, crop = false,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).padding(bottom = 8.dp)
                        .clip(RoundedCornerShape(10.dp)).clickable { viewing = name }
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                Text(cur.reasonType, fontWeight = FontWeight.Medium)
                if (cur.careless) {
                    Text("  低级错误：${cur.carelessType}", color = RedPen)
                }
            }
            if (cur.reasonNote.isNotBlank()) Text(cur.reasonNote, modifier = Modifier.padding(top = 4.dp))

            if (cur.keyPoints.isNotBlank()) {
                SectionTitle("要点总结")
                Text(cur.keyPoints, lineHeight = 22.sp)
            }
            if (cur.question.isNotBlank()) Text(cur.question)
            if (cur.topic.isNotBlank()) Text("知识点 · ${cur.topic}")
            VariantExercise(cur)
            if (cur.aiSummary.isNotBlank()) {
                SectionTitle("AI 要点")
                Text(cur.aiSummary, lineHeight = 22.sp)
            }

            SectionTitle("复习")
            Text(Scheduler.describe(cur) + "，已复习 ${cur.reviewCount} 次",
                color = if (cur.mastered) CheckGreen else MaterialTheme.colorScheme.onSurface)
            cur.nextReviewAt?.let { if (!cur.mastered) Text("下次：${fmtDate(it)}", fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (logs.isNotEmpty()) {
                Gap(6.dp)
                Text(
                    logs.take(10).joinToString("  ") { "${fmtDate(it.reviewedAt)} ${Scheduler.RATING_LABELS[it.rating]}" },
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Gap(16.dp)
            Button(
                modifier = Modifier.fillMaxWidth().height(50.dp),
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
                }
            ) { Text(if (cur.mastered) "取消已掌握，重新加入复习" else "✓ 已经掌握，不再推送") }
            Gap(32.dp)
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
                                db.mistakes().delete(target.id)
                                ImageStore.delete(ctx, target.imageNames())
                            }
                        }
                        nav.popBackStack()
                    }
                }) { Text("删除", color = RedPen) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } }
        )
    }
}
