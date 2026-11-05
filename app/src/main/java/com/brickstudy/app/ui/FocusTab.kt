package com.brickstudy.app.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.brickstudy.app.audio.MusicPlayer
import com.brickstudy.app.audio.SoundEngine
import com.brickstudy.app.data.AppDatabase
import com.brickstudy.app.data.Mistake
import com.brickstudy.app.data.Prefs
import com.brickstudy.app.data.SessionStore
import com.brickstudy.app.focus.FocusController
import com.brickstudy.app.focus.RootShell
import com.brickstudy.app.review.Scheduler
import com.brickstudy.app.scene.SceneBackground
import com.brickstudy.app.scene.Scenes
import com.brickstudy.app.ui.theme.RedPen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

private data class Preset(val name: String, val focus: Int, val brk: Int, val rounds: Int)

private val PRESETS = listOf(
    Preset("25+5 × 4", 25, 5, 4),
    Preset("45+10 × 3", 45, 10, 3),
    Preset("50+10 × 3", 50, 10, 3),
    Preset("60+10 × 2", 60, 10, 2),
    Preset("90 一口气", 90, 0, 1),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FocusTab(nav: NavHostController) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { Prefs(ctx) }
    val db = remember { AppDatabase.get(ctx) }
    var sceneId by remember { mutableStateOf(prefs.sceneId) }
    var focus by remember { mutableIntStateOf(prefs.focusMin) }
    var brk by remember { mutableIntStateOf(prefs.breakMin) }
    var rounds by remember { mutableIntStateOf(prefs.rounds) }
    var ambient by remember { mutableStateOf(prefs.ambient) }
    var ambientVol by remember { mutableFloatStateOf(prefs.ambientVolume) }
    var musicOn by remember { mutableStateOf(prefs.musicOn) }
    var musicVol by remember { mutableFloatStateOf(prefs.musicVolume) }
    var musicCount by remember { mutableIntStateOf(prefs.musicUris.size) }
    var previewing by remember { mutableStateOf(false) }
    var photoVersion by remember { mutableLongStateOf(0L) }
    var label by remember { mutableStateOf("") }
    var rooted by remember { mutableStateOf<Boolean?>(null) }
    var carelessReminder by remember { mutableStateOf<List<Mistake>?>(null) }
    var error by remember { mutableStateOf("") }
    val active = SessionStore(ctx).active

    val scene = Scenes.get(sceneId)
    val photo = remember(sceneId, photoVersion) { Scenes.photo(ctx, sceneId) }
    val plan = FocusController.Plan.clamp(focus, brk, rounds)
    val effectiveAmbient = ambient.ifBlank { scene.ambient }

    LaunchedEffect(Unit) { rooted = withContext(Dispatchers.IO) { RootShell.isRooted(force = true) } }
    // 离开这一页时停掉试听（自习中的声音不动）
    DisposableEffect(Unit) {
        onDispose {
            if (!SessionStore(ctx).active) { SoundEngine.stopAmbient(); MusicPlayer.stop() }
        }
    }
    LaunchedEffect(previewing, effectiveAmbient) {
        if (previewing) SoundEngine.setAmbient(effectiveAmbient, ambientVol)
        else if (!SessionStore(ctx).active) SoundEngine.stopAmbient()
    }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) { Scenes.setPhoto(ctx, sceneId, uri) }
            if (!ok) error = "照片导入失败"
            photoVersion = System.currentTimeMillis()
        }
    }
    val pickMusic = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach {
                runCatching {
                    ctx.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            prefs.musicUris = (prefs.musicUris + uris.map { it.toString() }).distinct()
            musicCount = prefs.musicUris.size
        }
    }

    val weekStart = remember { Scheduler.dayStart(System.currentTimeMillis(), -6) }
    val week by remember { db.focus().observeSince(weekStart) }.collectAsState(initial = emptyList())
    val recent by remember { db.focus().observeRecent() }.collectAsState(initial = emptyList())
    val unlocks by remember { db.focus().observeUnlocks() }.collectAsState(initial = emptyList())

    fun savePlan(p: FocusController.Plan) {
        focus = p.focusMin; brk = p.breakMin; rounds = p.rounds
        prefs.focusMin = p.focusMin; prefs.breakMin = p.breakMin; prefs.rounds = p.rounds
    }

    fun doStart() {
        scope.launch {
            previewing = false
            FocusController.start(ctx, plan, label.trim(), sceneId)
                .onFailure { error = it.message ?: "启动失败" }
        }
    }

    Screen(title = "自习室", isTab = true) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            // —— 场景大图 ——
            Box(Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(22.dp))) {
                SceneBackground(scene, Modifier.fillMaxSize(), photo = photo, animated = prefs.animatedScene,
                    photoVersion = photoVersion)
                Box(Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color(0xAA000000)))
                ))
                Column(Modifier.align(Alignment.BottomStart).padding(18.dp)) {
                    Text(
                        if (active) "自习进行中" else "开启你的${scene.name}自习室",
                        color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        if (active) "点下面的按钮回去" else
                            "${plan.rounds} 轮，每轮专注 ${plan.focusMin} 分钟" +
                            (if (plan.rounds > 1 && plan.breakMin > 0) "，休息 ${plan.breakMin} 分钟" else "") +
                            "，共 ${plan.totalMin} 分钟",
                        color = Color(0xCCFFFFFF), fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)
                    )
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                if (active) FocusController.openFocusScreen(ctx)
                                else scope.launch {
                                    val list = if (prefs.showCarelessBeforeFocus) db.mistakes().recentCareless(3) else emptyList()
                                    if (list.isEmpty()) doStart() else carelessReminder = list
                                }
                            },
                            enabled = active || rooted != null,
                            colors = ButtonDefaults.buttonColors(containerColor = scene.accent, contentColor = Color(0xFF1B1B1B))
                        ) { Text(if (active) "回到自习室" else "开始自习") }
                        if (!active) {
                            OutlinedButton(onClick = { previewing = !previewing }) {
                                Text(if (previewing) "停止试听" else "试听 ${SoundEngine.nameOf(effectiveAmbient)}", color = Color.White)
                            }
                        }
                    }
                }
            }
            if (error.isNotEmpty()) Text(error, color = RedPen, modifier = Modifier.padding(top = 8.dp))

            if (!active) {
                // —— 选场景 ——
                SectionTitle("学习场景")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Scenes.ALL.forEach { s ->
                        val selected = s.id == sceneId
                        Box(
                            Modifier.size(132.dp, 88.dp).clip(RoundedCornerShape(14.dp))
                                .border(if (selected) 2.dp else 0.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(14.dp))
                                .clickable {
                                    sceneId = s.id; prefs.sceneId = s.id
                                    if (ambient.isNotBlank() && ambient == s.ambient) { ambient = ""; prefs.ambient = "" }
                                }
                        ) {
                            SceneBackground(s, Modifier.fillMaxSize(), photo = Scenes.photo(ctx, s.id), animated = false,
                                photoVersion = photoVersion)
                            Column(
                                Modifier.align(Alignment.BottomStart).fillMaxWidth()
                                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xB3000000))))
                                    .padding(8.dp)
                            ) {
                                Text(s.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                Text(s.desc, color = Color(0xBFFFFFFF), fontSize = 9.sp, maxLines = 1)
                            }
                        }
                    }
                }
                Row(Modifier.padding(top = 6.dp)) {
                    TextButton(onClick = {
                        pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) { Text("把「${scene.name}」换成自己的照片") }
                    if (photo != null) {
                        TextButton(onClick = {
                            Scenes.clearPhoto(ctx, sceneId); photoVersion = System.currentTimeMillis()
                        }) { Text("恢复插画") }
                    }
                }

                // —— 节奏 ——
                SectionTitle("节奏（最长 ${FocusController.MAX_MINUTES / 60} 小时）")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PRESETS.forEach { p ->
                        FilterChip(
                            selected = focus == p.focus && brk == p.brk && rounds == p.rounds,
                            onClick = { savePlan(FocusController.Plan.clamp(p.focus, p.brk, p.rounds)) },
                            label = { Text(p.name) }
                        )
                    }
                }
                Stepper("每轮专注", focus, 5..120, unit = " 分") {
                    savePlan(FocusController.Plan.clamp(it, brk, rounds))
                }
                Stepper("中间休息", brk, 0..30, unit = " 分") {
                    savePlan(FocusController.Plan.clamp(focus, it, rounds))
                }
                Stepper("轮数", rounds, 1..8, unit = " 轮") {
                    savePlan(FocusController.Plan.clamp(focus, brk, it))
                }
                Text(
                    "合计 ${plan.totalMin} 分钟，其中专注 ${plan.focusTotalMin} 分钟。阶段切换时会响一声。",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // —— 声音 ——
                SectionTitle("背景音（实时合成，不占空间）")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = ambient.isBlank(),
                        onClick = { ambient = ""; prefs.ambient = "" },
                        label = { Text("跟随场景（${SoundEngine.nameOf(scene.ambient)}）") }
                    )
                    SoundEngine.AMBIENTS.forEach { a ->
                        FilterChip(
                            selected = ambient == a.id,
                            onClick = { ambient = a.id; prefs.ambient = a.id },
                            label = { Text(a.name) }
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("音量", Modifier.padding(end = 12.dp))
                    Slider(
                        ambientVol, {
                            ambientVol = it; SoundEngine.volume = it
                        }, Modifier.weight(1f),
                        onValueChangeFinished = { prefs.ambientVolume = ambientVol }
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("本地音乐")
                        Text(if (musicCount > 0) "已选 $musicCount 首，和背景音一起循环播放" else "还没有选音乐",
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(musicOn, {
                        musicOn = it; prefs.musicOn = it
                        if (!it) MusicPlayer.stop()
                        else if (previewing) MusicPlayer.play(ctx, prefs.musicUris, musicVol)
                    }, enabled = musicCount > 0)
                }
                Row {
                    TextButton(onClick = { pickMusic.launch(arrayOf("audio/*")) }) { Text("添加音乐") }
                    if (musicCount > 0) TextButton(onClick = {
                        prefs.musicUris = emptyList(); musicCount = 0; musicOn = false; prefs.musicOn = false
                        MusicPlayer.stop()
                    }) { Text("清空") }
                }
                if (musicCount > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("音乐音量", Modifier.padding(end = 12.dp))
                        Slider(
                            musicVol, { musicVol = it; MusicPlayer.setVolume(it) }, Modifier.weight(1f),
                            onValueChangeFinished = { prefs.musicVolume = musicVol }
                        )
                    }
                }

                // —— 开始前 ——
                SectionTitle("这次要完成什么")
                OutlinedTextField(
                    label, { label = it }, Modifier.fillMaxWidth(),
                    placeholder = { Text("可不填，例如：数学卷子第二大题") }, singleLine = true,
                )
                val modeText = when {
                    rooted == null -> "正在检查 Root……"
                    rooted == true && prefs.rootLockdown ->
                        "黑砖模式：只能用 ${prefs.whitelist.size} 个白名单应用，通知全部屏蔽，来电静音显示"
                    rooted == true -> "Root 可用，但黑砖模式已在设置里关闭，只计时"
                    else -> "没有获取到 Root 授权，只计时不控屏"
                }
                Text(modeText, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp))
                Text("今天还能暂停 ${prefs.pausesLeft()} 次（每次 ${prefs.pauseMinutes} 分钟），解锁 ${prefs.unlocksLeft()} 次",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
                Row {
                    TextButton(onClick = { nav.navigate("whitelist") }) { Text("白名单应用") }
                    TextButton(onClick = { nav.navigate("settings") }) { Text("更多设置") }
                }
            }

            // —— 统计 ——
            val todayStart = Scheduler.dayStart(System.currentTimeMillis(), 0)
            val todayMin = week.filter { it.startAt >= todayStart }.sumOf { it.focusedMs } / 60_000
            val weekMin = week.sumOf { it.focusedMs } / 60_000
            SectionTitle("最近 7 天")
            Text("今天 $todayMin 分钟，7 天合计 ${weekMin / 60} 小时 ${weekMin % 60} 分钟")
            Gap(8.dp)
            WeekBars(week.map { it.startAt to it.focusedMs })

            if (recent.isNotEmpty()) {
                SectionTitle("自习记录")
                recent.take(15).forEach { s ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                        Text(fmtDateTime(s.startAt), Modifier.weight(1f), fontSize = 14.sp)
                        Text("${s.focusedMs / 60_000}/${s.plannedMinutes} 分钟", fontSize = 14.sp)
                        Text(
                            when (s.status) { "DONE" -> "  完成"; "UNLOCKED" -> "  解锁"; else -> "  进行中" },
                            color = if (s.status == "UNLOCKED") RedPen else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 14.sp
                        )
                    }
                }
            }

            if (unlocks.isNotEmpty()) {
                SectionTitle("解锁时你给自己的理由")
                unlocks.take(8).forEach { u ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Text(fmtDateTime(u.time) + "，还剩 ${u.remainingMs / 60_000} 分钟",
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("要去做：${u.answer1}", fontSize = 14.sp)
                        Text("不能等的原因：${u.answer2}", fontSize = 14.sp)
                        Text("给自己：${u.answer3}", fontSize = 14.sp)
                    }
                }
            }
            Gap(32.dp)
        }
    }

    carelessReminder?.let { list ->
        AlertDialog(
            onDismissRequest = { carelessReminder = null },
            title = { Text("开始前，再看一眼这些低级错误") },
            text = {
                Column {
                    list.forEach { m ->
                        Text("${m.carelessType.ifBlank { "低级错误" }}：${m.reasonNote.ifBlank { m.subject }}",
                            modifier = Modifier.padding(vertical = 4.dp))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { carelessReminder = null; doStart() }) { Text("记住了，开始") }
            },
            dismissButton = { TextButton(onClick = { carelessReminder = null }) { Text("再等等") } }
        )
    }
}

/** 7 天柱状图 */
@Composable
private fun WeekBars(data: List<Pair<Long, Long>>) {
    val days = (6 downTo 0).map { Scheduler.dayStart(System.currentTimeMillis(), -it) }
    val totals = days.map { d -> data.filter { it.first >= d && it.first < d + 86_400_000L }.sumOf { it.second } / 60_000f }
    val max = (totals.maxOrNull() ?: 0f).coerceAtLeast(30f)
    val barColor = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    Canvas(Modifier.fillMaxWidth().height(110.dp)) {
        val gap = 12.dp.toPx()
        val w = (size.width - gap * 6) / 7
        totals.forEachIndexed { i, v ->
            val x = i * (w + gap)
            drawRoundRect(track, Offset(x, 0f), Size(w, size.height), CornerRadius(6.dp.toPx()))
            val h = size.height * (v / max)
            drawRoundRect(barColor, Offset(x, size.height - h), Size(w, h), CornerRadius(6.dp.toPx()))
        }
    }
    Row(Modifier.fillMaxWidth()) {
        days.forEach { d ->
            val c = Calendar.getInstance().apply { timeInMillis = d }
            val names = listOf("日", "一", "二", "三", "四", "五", "六")
            Text(names[c.get(Calendar.DAY_OF_WEEK) - 1], Modifier.weight(1f), fontSize = 12.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
