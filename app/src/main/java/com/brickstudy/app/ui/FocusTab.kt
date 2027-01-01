package com.brickstudy.app.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.brickstudy.app.audio.MusicPlayer
import com.brickstudy.app.audio.SoundEngine
import com.brickstudy.app.data.AppDatabase
import com.brickstudy.app.data.Mistake
import com.brickstudy.app.data.Prefs
import com.brickstudy.app.data.SessionStore
import com.brickstudy.app.focus.DeviceCompat
import com.brickstudy.app.focus.FocusController
import com.brickstudy.app.focus.FocusService
import com.brickstudy.app.focus.RootShell
import com.brickstudy.app.review.Scheduler
import com.brickstudy.app.scene.Scenes
import com.brickstudy.app.ui.theme.CheckGreen
import com.brickstudy.app.ui.theme.Lamp
import com.brickstudy.app.ui.theme.RedPen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

private val DURATION_PRESETS = listOf(25, 45, 60, 90, 120)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FocusTab(nav: NavHostController) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { Prefs(ctx) }
    val db = remember { AppDatabase.get(ctx) }
    val resumeTick = rememberResumeTick()

    val scene = Scenes.black
    var minutes by rememberSaveable { mutableStateOf(prefs.focusMin.toString()) }
    var pomodoroOn by remember { mutableStateOf(prefs.pomodoroEnabled) }
    var breakMin by remember { mutableIntStateOf(prefs.breakMin.coerceIn(5, 30)) }
    var rounds by remember { mutableIntStateOf(prefs.rounds.coerceIn(2, 6)) }

    val duration = minutes.toIntOrNull()?.takeIf { it in 1..FocusController.MAX_MINUTES }
    val plan = duration?.let {
        if (pomodoroOn) FocusController.Plan.clamp(it, breakMin, rounds)
        else FocusController.Plan(it, 0, 1)
    }

    var ambient by remember { mutableStateOf(prefs.ambient) }
    var ambientVol by remember { mutableFloatStateOf(prefs.ambientVolume) }
    var musicOn by remember { mutableStateOf(prefs.musicOn) }
    var musicVol by remember { mutableFloatStateOf(prefs.musicVolume) }
    var musicCount by remember { mutableIntStateOf(prefs.musicUris.size) }
    var previewing by remember { mutableStateOf(false) }
    var label by rememberSaveable { mutableStateOf("") }
    var rooted by remember { mutableStateOf<Boolean?>(null) }
    var carelessReminder by remember { mutableStateOf<List<Mistake>?>(null) }
    var error by remember { mutableStateOf("") }

    val store = remember { SessionStore(ctx) }
    val active = remember(resumeTick) { store.active }
    val activeRem = remember(resumeTick, active) { if (active) store.remainingMs() else 0L }
    val guard = remember(resumeTick) { DeviceCompat.guardStatus(ctx) }
    val guardLevel = guard.level(rooted == true, prefs.rootLockdown)
    val effectiveAmbient = ambient.ifBlank { scene.ambient }

    LaunchedEffect(resumeTick) {
        rooted = withContext(Dispatchers.IO) { RootShell.isRooted(force = true) }
    }
    DisposableEffect(Unit) {
        onDispose {
            if (!SessionStore(ctx).active) {
                SoundEngine.stopAmbient()
                MusicPlayer.stop()
            }
        }
    }
    LaunchedEffect(previewing, effectiveAmbient) {
        if (previewing) SoundEngine.setAmbient(effectiveAmbient, ambientVol)
        else if (!SessionStore(ctx).active) SoundEngine.stopAmbient()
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

    val now = remember(resumeTick) { System.currentTimeMillis() }
    val weekStart = remember(resumeTick) { Scheduler.dayStart(now, -6) }
    val week by remember(weekStart) { db.focus().observeSince(weekStart) }.collectAsState(initial = emptyList())
    val recent by remember { db.focus().observeRecent() }.collectAsState(initial = emptyList())
    val unlocks by remember { db.focus().observeUnlocks() }.collectAsState(initial = emptyList())

    fun doStart() {
        val chosen = plan ?: return
        prefs.focusMin = chosen.focusMin
        prefs.pomodoroEnabled = pomodoroOn
        if (pomodoroOn) {
            prefs.breakMin = chosen.breakMin
            prefs.rounds = chosen.rounds
        }
        scope.launch {
            previewing = false
            FocusController.start(ctx, chosen, label.trim(), scene.id)
                .onFailure { error = it.message ?: "启动失败" }
        }
    }

    Screen(title = "自习室", subtitle = "横屏倒计时 · 沉浸专注", isTab = true) { pad ->
        Column(
            Modifier
                .padding(pad)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // —— 顶部黑砖主视觉卡片 ——
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFF14171A), Color(0xFF0A0C0E))
                        )
                    )
                    .border(1.dp, Lamp.copy(alpha = 0.25f), RoundedCornerShape(20.dp))
                    .padding(20.dp),
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TagPill(
                            text = if (active) "进行中" else guardLevel.label,
                            containerColor = Lamp.copy(alpha = 0.18f),
                            contentColor = Lamp,
                        )
                        if (effectiveAmbient != "none") {
                            TagPill(
                                text = SoundEngine.nameOf(effectiveAmbient),
                                containerColor = Color(0x1FFFFFFF),
                                contentColor = Color(0xCCFFFFFF),
                            )
                        }
                    }
                    Gap(14.dp)
                    Text(
                        if (active) "自习进行中 · 剩 ${FocusService.fmt(activeRem)}"
                        else plan?.let {
                            if (it.rounds > 1) "${it.focusMin} 分钟 × ${it.rounds} 轮"
                            else "${it.focusMin} 分钟专注倒计时"
                        } ?: "请设置自习时长",
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        if (active) "点击下方按钮立即回到全屏倒计时界面"
                        else plan?.let {
                            if (it.rounds > 1) "轮间休息 ${it.breakMin} 分钟 · 合计 ${it.totalMin} 分钟（其中专注 ${it.focusTotalMin} 分钟）"
                            else "横屏纯黑倒计时 + 高质量动态鼓励语"
                        } ?: "支持 1 – ${FocusController.MAX_MINUTES} 分钟",
                        color = Color(0xAAFFFFFF),
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Gap(16.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                if (active) FocusController.openFocusScreen(ctx)
                                else scope.launch {
                                    val list = if (prefs.showCarelessBeforeFocus) db.mistakes().recentCareless(3) else emptyList()
                                    if (list.isEmpty()) doStart() else carelessReminder = list
                                }
                            },
                            enabled = active || (rooted != null && plan != null),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Lamp, contentColor = Color(0xFF181612)),
                        ) { Text(if (active) "回到自习室" else "开始自习", fontWeight = FontWeight.SemiBold) }
                        if (!active) {
                            OutlinedButton(
                                onClick = { previewing = !previewing },
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text(
                                    if (previewing) "停止试听" else "试听 ${SoundEngine.nameOf(effectiveAmbient)}",
                                    color = Color(0xE6FFFFFF),
                                )
                            }
                        }
                    }
                }
            }

            if (error.isNotEmpty()) {
                Text(error, color = RedPen, fontSize = 13.sp)
            }

            if (!active) {
                // —— 时长与番茄节律卡片 ——
                SurfaceCard {
                    Text("专注时长", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Gap(8.dp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DURATION_PRESETS.forEach { preset ->
                            FilterChip(
                                selected = duration == preset,
                                onClick = { minutes = preset.toString() },
                                label = { Text("${preset}分") },
                            )
                        }
                    }
                    Gap(8.dp)
                    OutlinedTextField(
                        value = minutes,
                        onValueChange = { if (it.length <= 3 && it.all { c -> c in '0'..'9' }) minutes = it },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        label = { Text("自定义专注分钟（1–${FocusController.MAX_MINUTES}）") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        isError = minutes.isNotEmpty() && duration == null,
                    )
                    Gap(12.dp)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("多轮番茄模式", fontWeight = FontWeight.Medium, fontSize = 14.5.sp)
                            Text(
                                "自动交替专注与轮间休息，切换时响铃提醒",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(pomodoroOn, { pomodoroOn = it; prefs.pomodoroEnabled = it })
                    }
                    if (pomodoroOn) {
                        Gap(6.dp)
                        Stepper("轮间休息", breakMin, 5..30, unit = " 分", step = 5) {
                            breakMin = it; prefs.breakMin = it
                        }
                        Stepper("专注轮数", rounds, 2..6, unit = " 轮") {
                            rounds = it; prefs.rounds = it
                        }
                        if (plan != null && plan.rounds < rounds) {
                            Text(
                                "单次总时长上限 ${FocusController.MAX_MINUTES} 分钟，已自动调整为 ${plan.rounds} 轮（共 ${plan.totalMin} 分钟）",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }

                // —— 本次目标与锁屏说明 ——
                SurfaceCard {
                    Text("本次目标（可选）", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Gap(8.dp)
                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        placeholder = { Text("例如：物理电磁感应大题 / 背完 40 个词") },
                        singleLine = true,
                    )
                    Gap(10.dp)
                    val modeText = when {
                        rooted == null -> "正在检查 Root 权限……"
                        rooted == true && prefs.rootLockdown ->
                            "黑砖强控已就绪：仅放行 ${prefs.whitelist.size} 个白名单应用，屏蔽通知，来电静音显示"
                        guard.canBlockApps ->
                            "无 Root 强效守护已就绪（${guard.readyCount}/${guard.totalCount}）：切出非白名单应用将自动全屏拦截" +
                                if (guard.dnd) "，并开启勿扰屏蔽通知" else ""
                        else ->
                            "当前无 Root（已获 ${guard.readyCount}/${guard.totalCount} 项守护权限）。开启使用情况访问与悬浮窗即可在无 Root 下拦截分心应用。"
                    }
                    Text(modeText, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (rooted == false && !guard.canBlockApps) {
                        Gap(8.dp)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!guard.usageStats) {
                                OutlinedButton(onClick = { DeviceCompat.openUsageStatsSettings(ctx) }) {
                                    Text("开启前台监测", fontSize = 12.5.sp)
                                }
                            }
                            if (!guard.overlay) {
                                OutlinedButton(onClick = { DeviceCompat.openOverlaySettings(ctx) }) {
                                    Text("开启悬浮拦截罩", fontSize = 12.5.sp)
                                }
                            }
                            if (!guard.dnd) {
                                OutlinedButton(onClick = { DeviceCompat.openDndSettings(ctx) }) {
                                    Text("开启勿扰屏蔽", fontSize = 12.5.sp)
                                }
                            }
                        }
                    }
                    Text(
                        "今日剩余：暂停 ${prefs.pausesLeft()} 次（每次 ${prefs.pauseMinutes} 分） · 解锁 ${prefs.unlocksLeft()} 次",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Gap(4.dp)
                    Row {
                        TextButton(onClick = { nav.navigate("whitelist") }) { Text("管理白名单应用") }
                        TextButton(onClick = { nav.navigate("settings") }) { Text("自习室设置") }
                    }
                }

                // —— 声音与音乐卡片 ——
                SurfaceCard {
                    Text("白噪音与本地音乐", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text(
                        "实时合成，不占存储空间",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Gap(8.dp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = ambient.isBlank(),
                            onClick = { ambient = ""; prefs.ambient = "" },
                            label = { Text("默认（${SoundEngine.nameOf(scene.ambient)}）", fontSize = 13.sp) },
                        )
                        SoundEngine.AMBIENTS.forEach { a ->
                            FilterChip(
                                selected = ambient == a.id,
                                onClick = { ambient = a.id; prefs.ambient = a.id },
                                label = { Text(a.name, fontSize = 13.sp) },
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("背景音", fontSize = 13.sp, modifier = Modifier.width(52.dp))
                        Slider(
                            ambientVol,
                            { ambientVol = it; SoundEngine.volume = it },
                            Modifier.weight(1f),
                            onValueChangeFinished = { prefs.ambientVolume = ambientVol },
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("本地音乐", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text(
                                if (musicCount > 0) "已选 $musicCount 首，与背景音叠加循环" else "未选择本地音频",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            musicOn,
                            {
                                musicOn = it; prefs.musicOn = it
                                if (!it) MusicPlayer.stop()
                                else if (previewing) MusicPlayer.play(ctx, prefs.musicUris, musicVol)
                            },
                            enabled = musicCount > 0,
                        )
                    }
                    Row {
                        TextButton(onClick = { pickMusic.launch(arrayOf("audio/*")) }) { Text("添加音频") }
                        if (musicCount > 0) {
                            TextButton(onClick = {
                                prefs.musicUris = emptyList(); musicCount = 0; musicOn = false; prefs.musicOn = false
                                MusicPlayer.stop()
                            }) { Text("清空", color = RedPen) }
                        }
                    }
                    if (musicCount > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("音乐", fontSize = 13.sp, modifier = Modifier.width(52.dp))
                            Slider(
                                musicVol,
                                { musicVol = it; MusicPlayer.setVolume(it) },
                                Modifier.weight(1f),
                                onValueChangeFinished = { prefs.musicVolume = musicVol },
                            )
                        }
                    }
                }
            }

            // —— 近 7 天专注统计卡片 ——
            val todayStart = Scheduler.dayStart(now, 0)
            val todayMin = week.filter { it.startAt >= todayStart }.sumOf { it.focusedMs } / 60_000
            val weekMin = week.sumOf { it.focusedMs } / 60_000
            val finishedCnt = week.count { it.status == "DONE" }
            val endedCnt = week.count { it.status == "DONE" || it.status == "UNLOCKED" }
            val completionRate = if (endedCnt == 0) 100 else (finishedCnt * 100 / endedCnt)

            SurfaceCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("最近 7 天专注", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                    if (endedCnt > 0) {
                        TagPill(
                            "完成率 $completionRate%",
                            MaterialTheme.colorScheme.tertiaryContainer,
                            CheckGreen,
                        )
                    }
                }
                Text(
                    "今天 $todayMin 分钟 · 7 天累计 ${weekMin / 60} 小时 ${weekMin % 60} 分钟",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Gap(12.dp)
                WeekBars(week.map { it.startAt to it.focusedMs }, now)
            }

            // —— 最近记录 ——
            if (recent.isNotEmpty()) {
                SurfaceCard {
                    Text("最近自习记录", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Gap(8.dp)
                    recent.take(12).forEach { s ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    s.label.ifBlank { fmtDateTime(s.startAt) },
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                )
                                if (s.label.isNotBlank()) {
                                    Text(fmtDateTime(s.startAt), fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Text(
                                "${s.focusedMs / 60_000}/${s.plannedMinutes} 分",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(end = 8.dp),
                            )
                            TagPill(
                                text = when (s.status) { "DONE" -> "完成"; "UNLOCKED" -> "解锁"; else -> "进行中" },
                                containerColor = when (s.status) {
                                    "DONE" -> MaterialTheme.colorScheme.tertiaryContainer
                                    "UNLOCKED" -> MaterialTheme.colorScheme.secondaryContainer
                                    else -> MaterialTheme.colorScheme.primaryContainer
                                },
                                contentColor = when (s.status) {
                                    "DONE" -> CheckGreen
                                    "UNLOCKED" -> RedPen
                                    else -> MaterialTheme.colorScheme.onPrimaryContainer
                                },
                            )
                        }
                    }
                }
            }

            // —— 解锁反思记录 ——
            if (unlocks.isNotEmpty()) {
                SurfaceCard {
                    Text("解锁反思记录", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text(
                        "回头看看当初打断专注的理由，值不值得",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Gap(8.dp)
                    unlocks.take(6).forEach { u ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                "${fmtDateTime(u.time)} · 剩余 ${u.remainingMs / 60_000} 分钟时解锁",
                                fontSize = 11.5.sp,
                                color = RedPen,
                            )
                            Text("去做什么：${u.answer1}", fontSize = 13.sp)
                            Text("不能等的原因：${u.answer2}", fontSize = 13.sp)
                            Text("给自己的话：${u.answer3}", fontSize = 13.sp)
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
        }
    }

    carelessReminder?.let { list ->
        AlertDialog(
            onDismissRequest = { carelessReminder = null },
            title = { Text("开始前，再看一眼这些低级错误") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    list.forEach { m ->
                        Text("• ${m.carelessType.ifBlank { "低级错误" }}：${m.reasonNote.ifBlank { m.subject }}")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { carelessReminder = null; doStart() }) { Text("记住了，开始自习") }
            },
            dismissButton = { TextButton(onClick = { carelessReminder = null }) { Text("再等等") } },
        )
    }
}

/** 7 天柱状图（带数值标签与今日高亮） */
@Composable
private fun WeekBars(data: List<Pair<Long, Long>>, now: Long) {
    val days = (6 downTo 0).map { Scheduler.dayStart(now, -it) }
    val totals = days.map { d ->
        data.filter { it.first >= d && it.first < d + 86_400_000L }.sumOf { it.second } / 60_000f
    }
    val max = (totals.maxOrNull() ?: 0f).coerceAtLeast(30f)
    val barColor = MaterialTheme.colorScheme.primary
    val todayColor = RedPen
    val track = MaterialTheme.colorScheme.surfaceVariant

    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        totals.forEachIndexed { idx, v ->
            Text(
                if (v >= 1f) "${v.toInt()}" else "",
                Modifier.weight(1f),
                fontSize = 10.5.sp,
                textAlign = TextAlign.Center,
                color = if (idx == 6) todayColor else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (idx == 6) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
    }
    Canvas(Modifier.fillMaxWidth().height(96.dp)) {
        val gap = 12.dp.toPx()
        val w = (size.width - gap * 6) / 7
        totals.forEachIndexed { i, v ->
            val x = i * (w + gap)
            drawRoundRect(track, Offset(x, 0f), Size(w, size.height), CornerRadius(6.dp.toPx()))
            val h = (size.height * (v / max)).coerceAtLeast(if (v > 0f) 4.dp.toPx() else 0f)
            if (h > 0f) {
                drawRoundRect(
                    if (i == 6) todayColor else barColor,
                    Offset(x, size.height - h),
                    Size(w, h),
                    CornerRadius(6.dp.toPx()),
                )
            }
        }
    }
    Gap(4.dp)
    Row(Modifier.fillMaxWidth()) {
        val names = listOf("日", "一", "二", "三", "四", "五", "六")
        days.forEachIndexed { idx, d ->
            val c = Calendar.getInstance().apply { timeInMillis = d }
            Text(
                if (idx == 6) "今" else names[c.get(Calendar.DAY_OF_WEEK) - 1],
                Modifier.weight(1f),
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                fontWeight = if (idx == 6) FontWeight.SemiBold else FontWeight.Normal,
                color = if (idx == 6) todayColor else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
