package com.brickstudy.app.focus

import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.brickstudy.app.audio.MusicPlayer
import com.brickstudy.app.audio.SoundEngine
import com.brickstudy.app.data.Prefs
import com.brickstudy.app.data.SessionStore
import com.brickstudy.app.scene.Scene
import com.brickstudy.app.scene.SceneBackground
import com.brickstudy.app.scene.Scenes
import com.brickstudy.app.ui.AppIcons
import com.brickstudy.app.ui.TodoList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Lamp = Color(0xFFF0B54A)
private val LampDim = Color(0x28F0B54A)
private val BreakGreen = Color(0xFF7CD4A6)
private val Dim = Color(0xFFB0B4B6)
private val Faint = Color(0xFF3A3F42)
private val RedPen = Color(0xFFE5675B)
private val GlassFill = Color(0x8012161A)
private val GlassLine = Color(0x26FFFFFF)
private val TextMain = Color(0xFFF4F1EC)
private val TextDim = Color(0xB3F4F1EC)
private val TextMuted = Color(0x73F4F1EC)

class FocusActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (android.os.Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
        // 让场景画面铺满挖孔/刘海区域（Pixel 的前摄挖孔），内容用 displayCutout 内边距避开
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideBars()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // 自习中返回键无效；结束后才能离开
                if (!SessionStore(this@FocusActivity).active) {
                    FocusController.clearFinished()
                    finish()
                }
            }
        })

        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Lamp, background = Color.Black)) {
                FocusScreen(
                    onLeave = {
                        runCatching { stopLockTask() }
                        FocusController.clearFinished()
                        finish()
                    },
                    onPinScreen = {
                        runCatching { startLockTask() }.isSuccess
                    },
                )
            }
        }
    }

    private fun hideBars() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideBars()
            return
        }
        // 失去焦点但界面还在前台 = 下拉了通知栏/控制中心，收回去
        lifecycleScope.launch {
            delay(250)
            val store = SessionStore(this@FocusActivity)
            if (!hasWindowFocus() && store.active && store.rootMode &&
                lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            ) {
                withContext(Dispatchers.IO) { Lockdown.collapseStatusBar() }
            }
        }
    }
}

private data class Snap(
    val active: Boolean = false,
    val sessionId: Long = 0,
    val label: String = "",
    val remaining: Long = 0,
    val plannedMs: Long = 0,
    val paused: Boolean = false,
    val pauseLeft: Long = 0,
    val rootMode: Boolean = false,
    val phase: FocusController.Phase = FocusController.Phase(false, 1, 1, 0, 1),
    val focused: Long = 0,
    val sceneId: String = "rain",
)

private fun snapOf(store: SessionStore, now: Long) = Snap(
    active = store.active,
    sessionId = store.sessionId,
    label = store.label,
    remaining = store.remainingMs(now),
    plannedMs = store.plannedMs,
    paused = store.paused,
    pauseLeft = (store.pauseEndsAt - now).coerceAtLeast(0),
    rootMode = store.rootMode,
    phase = FocusController.phaseOf(store, now),
    focused = FocusController.focusedMsOf(store, now),
    sceneId = store.sceneId,
)

private data class AppEntry(val pkg: String, val label: String, val icon: Bitmap?)

/** 场景上的半透明玻璃卡片 */
@Composable
private fun Glass(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(GlassFill)
            .border(1.dp, GlassLine, RoundedCornerShape(20.dp))
            .padding(16.dp),
        content = content,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FocusScreen(onLeave: () -> Unit, onPinScreen: () -> Boolean) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { Prefs(ctx) }
    val store = remember { SessionStore(ctx) }
    var snap by remember { mutableStateOf(snapOf(store, System.currentTimeMillis())) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var unlocking by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf("") }
    val finished by FocusController.finished.collectAsState()
    val status by FocusController.status.collectAsState()

    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            snap = snapOf(store, now)
            if (store.active) FocusController.tick(ctx)
            delay(250)
        }
    }
    LaunchedEffect(toast) {
        if (toast.isNotEmpty()) {
            delay(2500)
            toast = ""
        }
    }
    var apps by remember { mutableStateOf(emptyList<AppEntry>()) }
    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            prefs.whitelist.mapNotNull { p ->
                runCatching {
                    val ai = pm.getApplicationInfo(p, 0)
                    AppEntry(
                        p,
                        pm.getApplicationLabel(ai).toString(),
                        runCatching { pm.getApplicationIcon(ai).toBitmap(96, 96) }.getOrNull(),
                    )
                }.getOrNull()
            }.sortedBy { it.label }
        }
    }

    val scene = Scenes.black

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        SceneBackground(Modifier.fillMaxSize())

        when {
            finished != null -> Scrim { FinishedPage(finished!!, prefs, onLeave) }
            !snap.active && status.isEmpty() -> Scrim {
                FinishedPage(FocusController.Finished(0, false), prefs, onLeave, idle = true)
            }
            unlocking -> Scrim {
                UnlockFlow(
                    remaining = snap.remaining,
                    unlocksLeft = prefs.unlocksLeft(),
                    minChars = prefs.reflectMinChars,
                    onCancel = { unlocking = false },
                    onConfirm = { a, b, c ->
                        scope.launch {
                            val err = FocusController.emergencyUnlock(ctx, a, b, c)
                            if (err != null) toast = err
                            unlocking = false
                        }
                    },
                )
            }
            else -> {
                FullUi(
                    snap = snap,
                    now = now,
                    prefs = prefs,
                    scene = scene,
                    apps = apps,
                    onPause = {
                        scope.launch {
                            if (snap.paused) FocusController.resume(ctx)
                            else FocusController.pause(ctx)?.let { toast = it }
                        }
                    },
                    onUnlock = {
                        if (prefs.unlocksLeft() <= 0) toast = "今天的解锁额度已经用完了，坚持一下"
                        else unlocking = true
                    },
                    onLaunch = { pkg ->
                        ctx.packageManager.getLaunchIntentForPackage(pkg)?.let {
                            runCatching { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                .onFailure { toast = "打不开这个应用" }
                        }
                    },
                    onDial = {
                        runCatching {
                            ctx.startActivity(Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    },
                    onPinScreen = {
                        val ok = onPinScreen()
                        toast = if (ok) "已请求系统固定屏幕（按返回+多任务可解除）" else "当前系统未启用「固定屏幕」功能"
                    },
                )
            }
        }

        if (status.isNotEmpty()) {
            Box(
                Modifier.fillMaxSize().background(Color(0xD9000000)),
                contentAlignment = Alignment.Center,
            ) { Text(status, color = Lamp, fontSize = 18.sp) }
        }
        if (toast.isNotEmpty()) {
            Text(
                toast,
                color = Color.White,
                fontSize = 14.sp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 72.dp)
                    .background(Color(0xCC1A1D20), RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun Scrim(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0xD9000000)).windowInsetsPadding(WindowInsets.displayCutout)) {
        content()
    }
}

@Composable
private fun FullUi(
    snap: Snap,
    now: Long,
    prefs: Prefs,
    scene: Scene,
    apps: List<AppEntry>,
    onPause: () -> Unit,
    onUnlock: () -> Unit,
    onLaunch: (String) -> Unit,
    onDial: () -> Unit,
    onPinScreen: () -> Unit,
) {
    var panel by remember { mutableStateOf("") }
    var minimal by remember { mutableStateOf(false) }

    val phaseTotal = snap.phase.phaseTotal.coerceAtLeast(1L)
    val phaseRemaining = snap.phase.phaseRemaining.coerceAtLeast(0L)
    val phaseProgress = (1f - phaseRemaining.toFloat() / phaseTotal.toFloat()).coerceIn(0f, 1f)
    val quoteContext = StudyQuotes.contextFor(snap.paused || snap.phase.isBreak, phaseProgress)

    // 动态鼓励文案：每次新自习、跨进度阶段、每 8 分钟或轻触均自动切换且不重复
    val sessionQuoteIds = remember(snap.sessionId) { mutableSetOf<String>() }
    var quote by remember(snap.sessionId) {
        val first = StudyQuotes.next(prefs, quoteContext, sessionQuoteIds, now)
        sessionQuoteIds.add(first.id)
        mutableStateOf(first)
    }
    var lastQuoteAt by remember(snap.sessionId) { mutableLongStateOf(now) }
    var lastQuoteCtx by remember(snap.sessionId) { mutableStateOf(quoteContext) }

    fun rotateQuote(ctx: QuoteContext = quoteContext) {
        val next = StudyQuotes.next(prefs, ctx, sessionQuoteIds, System.currentTimeMillis())
        sessionQuoteIds.add(next.id)
        quote = next
        lastQuoteAt = System.currentTimeMillis()
        lastQuoteCtx = ctx
    }

    // 阶段变化或连续学习满 8 分钟自动柔和轮换一句
    LaunchedEffect(quoteContext, now / 30_000) {
        if (quoteContext != lastQuoteCtx || now - lastQuoteAt >= 8 * 60_000L) {
            rotateQuote(quoteContext)
        }
    }

    val wallClock = remember(now / 15_000) { SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(now)) }
    val dateStr = remember(now / 60_000) { SimpleDateFormat("M月d日 EEEE", Locale.CHINA).format(Date(now)) }
    val etaStr = remember(snap.paused, snap.remaining / 30_000, now / 30_000) {
        if (snap.paused) null
        else SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(now + snap.remaining))
    }
    val exam = remember(now / 300_000) { examLine(prefs, now) }
    val cfg = LocalConfiguration.current
    val countdownSize = if (cfg.screenHeightDp < 360) 74.sp else 96.sp
    val serif = FontFamily.Serif

    val accentColor = when {
        snap.paused -> RedPen
        snap.phase.isBreak -> BreakGreen
        else -> Lamp
    }
    val statusLabel = when {
        snap.paused -> "临时休息中"
        snap.phase.isBreak -> if (snap.phase.rounds > 1) "轮间休息 · 第 ${snap.phase.round}/${snap.phase.rounds} 轮" else "休息中"
        snap.phase.rounds > 1 -> "专注中 · 第 ${snap.phase.round}/${snap.phase.rounds} 轮"
        else -> "专注中"
    }

    Box(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.displayCutout)
            .clickable(
                enabled = minimal,
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
            ) { minimal = false }
            .padding(horizontal = 24.dp, vertical = 18.dp),
    ) {
        // —— 左上角：当前时间、日期与考试倒计时 ——
        Column(
            Modifier.align(Alignment.TopStart),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    wallClock,
                    color = if (minimal) TextMuted else TextMain.copy(alpha = 0.88f),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Medium,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
                AnimatedVisibility(!minimal, enter = fadeIn(), exit = fadeOut()) {
                    Text(
                        dateStr,
                        color = TextMuted,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(bottom = 2.dp),
                    )
                }
            }
            AnimatedVisibility(!minimal && exam != null, enter = fadeIn(), exit = fadeOut()) {
                if (exam != null) {
                    Text(
                        exam,
                        color = Lamp.copy(alpha = 0.82f),
                        fontSize = 12.sp,
                        letterSpacing = 0.5.sp,
                    )
                }
            }
        }

        // —— 右上角：状态与控制入口 ——
        AnimatedVisibility(
            visible = !minimal,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopEnd),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val curAmbient = SoundEngine.currentType
                if (curAmbient != "none") {
                    Text(
                        SoundEngine.nameOf(curAmbient),
                        color = TextMuted,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0x14FFFFFF))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
                GlassPill("极简", { minimal = true })
                GlassPill("自习菜单", { panel = "menu" })
            }
        }

        // —— 视觉中心：主倒计时 + 进度条 + 预计结束 ——
        Column(
            Modifier.align(Alignment.Center).padding(bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 阶段 + 目标标签
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.size(7.dp).background(accentColor, CircleShape))
                Text(
                    buildString {
                        append(statusLabel)
                        if (snap.label.isNotBlank()) append("  ·  ").append(snap.label)
                    },
                    color = if (minimal) TextMuted else TextDim,
                    fontSize = 14.sp,
                    letterSpacing = 1.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(6.dp))

            // 巨型主倒计时
            Text(
                FocusService.fmt(phaseRemaining),
                color = when {
                    snap.paused -> TextDim
                    snap.phase.isBreak -> BreakGreen
                    else -> TextMain
                },
                fontFamily = serif,
                fontSize = countdownSize,
                fontWeight = FontWeight.Normal,
                letterSpacing = 2.sp,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )

            // 细长进度条
            Box(
                Modifier
                    .widthIn(min = 200.dp, max = 380.dp)
                    .fillMaxWidth(0.52f)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0x24FFFFFF)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(phaseProgress)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(accentColor.copy(alpha = if (minimal) 0.55f else 0.9f)),
                )
            }

            Spacer(Modifier.height(10.dp))

            // 副状态栏：暂停倒计时 / 完成进度 / 预计结束时间
            val subInfo = when {
                snap.paused -> "临时休息剩余 ${FocusService.fmt(snap.pauseLeft)}  ·  点右上角菜单可提前继续"
                else -> buildString {
                    append("已完成 ${(phaseProgress * 100).toInt()}%")
                    if (etaStr != null) append("  ·  预计 $etaStr 结束")
                    if (snap.phase.rounds > 1) append("  ·  总剩 ${FocusService.fmt(snap.remaining)}")
                }
            }
            Text(
                subInfo,
                color = if (snap.paused) RedPen.copy(alpha = 0.9f) else TextMuted,
                fontSize = 12.5.sp,
                letterSpacing = 0.5.sp,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
        }

        // —— 底部：高质量动态鼓励语（轻触可换一句） ——
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 640.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable(
                    enabled = !minimal,
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                ) { rotateQuote() }
                .padding(horizontal = 16.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = quote,
                transitionSpec = { fadeIn(tween(550)) togetherWith fadeOut(tween(350)) },
                label = "studyQuote",
            ) { q ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        if (!minimal) {
                            Icon(
                                AppIcons.Sparkle,
                                contentDescription = "换一句鼓励",
                                tint = Lamp.copy(alpha = 0.65f),
                                modifier = Modifier.padding(end = 6.dp).size(13.dp),
                            )
                        }
                        Text(
                            q.text,
                            fontFamily = serif,
                            color = if (minimal) TextMuted else TextDim,
                            fontSize = 15.sp,
                            lineHeight = 22.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (q.author.isNotBlank() && !minimal) {
                        Text(
                            "—— ${q.author}",
                            color = TextMuted,
                            fontSize = 11.5.sp,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }
    }

    if (panel.isNotEmpty()) {
        Dialog(onDismissRequest = { panel = "" }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFF15181B))
                    .border(1.dp, GlassLine, RoundedCornerShape(22.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (panel == "todos") "今日待办" else "自习控制台",
                            color = TextMain,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "当前 $wallClock · 剩余 ${FocusService.fmt(snap.remaining)} · 已专注 ${snap.focused / 60_000} 分钟",
                            color = TextMuted,
                            fontSize = 12.sp,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                    }
                    GlassPill("关闭", { panel = "" })
                }

                if (panel == "todos") {
                    TodoList(TextMain, TextDim, scene.accent, GlassLine)
                    GlassPill("返回控制台", { panel = "menu" }, Modifier.fillMaxWidth())
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassPill("今日待办", { panel = "todos" }, Modifier.weight(1f))
                        GlassPill("换一句鼓励", { rotateQuote(); panel = "" }, Modifier.weight(1f), color = Lamp)
                        if (!snap.rootMode) {
                            GlassPill("固定屏幕", { panel = ""; onPinScreen() }, Modifier.weight(0.95f))
                        }
                    }
                    ControlBar(
                        snap = snap,
                        prefs = prefs,
                        scene = scene,
                        apps = apps,
                        onPause = { panel = ""; onPause() },
                        onUnlock = { panel = ""; onUnlock() },
                        onLaunch = { panel = ""; onLaunch(it) },
                        onDial = { panel = ""; onDial() },
                    )
                }
            }
        }
    }
}

@Composable
private fun ControlBar(
    snap: Snap,
    prefs: Prefs,
    scene: Scene,
    apps: List<AppEntry>,
    onPause: () -> Unit,
    onUnlock: () -> Unit,
    onLaunch: (String) -> Unit,
    onDial: () -> Unit,
) {
    var ambient by remember { mutableStateOf(SoundEngine.currentType) }
    var vol by remember { mutableFloatStateOf(prefs.ambientVolume) }
    var musicOn by remember { mutableStateOf(MusicPlayer.playing) }
    val ctx = LocalContext.current

    Glass(Modifier.fillMaxWidth()) {
        if (apps.isNotEmpty()) {
            Text("白名单应用", color = TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(bottom = 8.dp))
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                apps.forEach { a ->
                    Column(
                        Modifier.width(56.dp).clickable { onLaunch(a.pkg) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (a.icon != null) Image(a.icon.asImageBitmap(), a.label, Modifier.size(36.dp))
                        else Box(Modifier.size(36.dp).background(Faint, CircleShape))
                        Text(a.label, color = TextDim, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        // —— 声音 ——
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlassPill(SoundEngine.nameOf(ambient), onClick = {
                val ids = SoundEngine.AMBIENTS.map { it.id }
                val next = ids[(ids.indexOf(ambient) + 1).mod(ids.size)]
                ambient = next
                prefs.ambient = if (next == scene.ambient) "" else next
                SoundEngine.setAmbient(next, vol)
            })
            Slider(
                value = vol,
                onValueChange = {
                    vol = it
                    SoundEngine.volume = it
                    MusicPlayer.setVolume(it * 0.8f)
                },
                onValueChangeFinished = { prefs.ambientVolume = vol },
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                colors = SliderDefaults.colors(
                    thumbColor = scene.accent,
                    activeTrackColor = scene.accent,
                    inactiveTrackColor = Color(0x33FFFFFF),
                ),
            )
            if (prefs.musicUris.isNotEmpty()) {
                GlassPill(if (musicOn) "音乐 开" else "音乐 关", onClick = {
                    if (musicOn) MusicPlayer.stop() else MusicPlayer.play(ctx, prefs.musicUris, prefs.musicVolume)
                    musicOn = !musicOn
                    prefs.musicOn = musicOn
                })
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassPill(if (snap.paused) "继续自习" else "临时休息 ${prefs.pausesLeft()}", onPause, Modifier.weight(1f))
            GlassPill("拨号", onDial, Modifier.weight(0.75f))
            GlassPill("解锁 ${prefs.unlocksLeft()}", onUnlock, Modifier.weight(0.95f), color = RedPen)
        }
        val guard = remember { DeviceCompat.guardStatus(ctx) }
        Text(
            when {
                snap.rootMode -> "黑砖模式已启用 · 非白名单应用与通知已屏蔽"
                guard.canBlockApps -> "无 Root 强效守护已启用 · 切出非白名单应用将全屏拦截" + if (guard.dnd) " · 勿扰已开" else ""
                guard.dnd -> "无 Root 勿扰守护已启用 · 建议在设置补齐悬浮窗与使用情况权限"
                else -> "当前为纯计时模式 · 可在设置中开启无 Root 强效守护权限"
            },
            color = TextMuted,
            fontSize = 11.sp,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun GlassPill(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = TextMain) {
    Text(
        text,
        color = color,
        fontSize = 13.5.sp,
        textAlign = TextAlign.Center,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0x1CFFFFFF))
            .border(1.dp, GlassLine, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

private fun examLine(prefs: Prefs, now: Long): String? {
    if (prefs.examDate <= 0 || prefs.examName.isBlank()) return null
    val diff = prefs.examDate - now
    val days = diff / 86_400_000L + if (diff % 86_400_000L > 0) 1 else 0
    return if (days >= 0) "距离${prefs.examName}还有 $days 天" else null
}

@Composable
private fun PillButton(text: String, color: Color, onClick: () -> Unit) {
    Text(
        text,
        color = color,
        fontSize = 15.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(24.dp))
            .border(1.dp, color.copy(alpha = 0.55f), RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 10.dp),
    )
}

/** 紧急解锁：三个问题，每题至少写够字数，最后再冷静 10 秒 */
@Composable
private fun UnlockFlow(
    remaining: Long,
    unlocksLeft: Int,
    minChars: Int,
    onCancel: () -> Unit,
    onConfirm: (String, String, String) -> Unit,
) {
    val questions = listOf(
        "你解锁之后要去做什么？",
        "这件事真的不能等 ${FocusService.fmt(remaining)} 之后再做吗？为什么？",
        "你确定解锁之后不会后悔吗？写一句话给 ${FocusService.fmt(remaining)} 后的自己。",
    )
    var step by remember { mutableIntStateOf(0) }
    val answers = remember { mutableListOf("", "", "") }
    var input by remember { mutableStateOf("") }
    var cooldown by remember { mutableIntStateOf(10) }

    LaunchedEffect(step) {
        if (step == 3) {
            cooldown = 10
            while (cooldown > 0) {
                delay(1000)
                cooldown--
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 32.dp, vertical = 32.dp),
    ) {
        Text("紧急解锁", color = RedPen, fontSize = 22.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(6.dp))
        Text(
            "今天还能解锁 $unlocksLeft 次。解锁会直接结束本次自习，并记录你的回答。",
            color = Dim,
            fontSize = 13.sp,
        )
        Spacer(Modifier.height(24.dp))

        if (step < 3) {
            Text("${step + 1} / 3", color = Dim, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            Text(questions[step], color = Color.White, fontSize = 19.sp, lineHeight = 28.sp)
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.fillMaxWidth().height(110.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = Lamp,
                    unfocusedBorderColor = Faint,
                    cursorColor = Lamp,
                ),
            )
            val len = input.trim().length
            Text(
                if (len < minChars) "至少写 $minChars 个字（$len/$minChars）" else "可以继续了",
                color = if (len < minChars) Dim else Lamp,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 6.dp),
            )
            Spacer(Modifier.height(22.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                PillButton("算了，继续学习", Lamp, onCancel)
                PillButton("下一步", if (len >= minChars) RedPen else Faint) {
                    if (len >= minChars) {
                        answers[step] = input.trim()
                        input = ""
                        step++
                    }
                }
            }
        } else {
            Text("最后冷静一下", color = Color.White, fontSize = 20.sp)
            Spacer(Modifier.height(12.dp))
            Text("你写下的理由：", color = Dim, fontSize = 13.sp)
            answers.forEachIndexed { i, a ->
                Text(
                    "${i + 1}. $a",
                    color = Color.White,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Spacer(Modifier.height(28.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                PillButton("我不解锁了", Lamp, onCancel)
                PillButton(
                    if (cooldown > 0) "确认解锁（$cooldown）" else "确认解锁",
                    if (cooldown > 0) Faint else RedPen,
                ) {
                    if (cooldown <= 0) onConfirm(answers[0], answers[1], answers[2])
                }
            }
        }
    }
}

@Composable
private fun FinishedPage(
    f: FocusController.Finished,
    prefs: Prefs,
    onLeave: () -> Unit,
    idle: Boolean = false,
) {
    val closingQuote = remember(f.minutes, f.unlocked, idle) {
        if (!idle && !f.unlocked) StudyQuotes.next(prefs, QuoteContext.FINISHED) else null
    }
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        when {
            idle -> Text("现在没有进行中的自习", color = Dim, fontSize = 18.sp)
            f.unlocked -> {
                Text("已提前解锁", color = RedPen, fontSize = 26.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(10.dp))
                Text(
                    "本次已专注 ${f.minutes} 分钟。你的解锁理由已经保存，可以在自习室页面回顾。",
                    color = Dim,
                    fontSize = 14.5.sp,
                    textAlign = TextAlign.Center,
                )
            }
            else -> {
                Box(
                    Modifier
                        .size(116.dp)
                        .background(LampDim, CircleShape)
                        .border(1.5.dp, Lamp.copy(alpha = 0.6f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${f.minutes}", color = Lamp, fontSize = 40.sp, fontWeight = FontWeight.Medium)
                        Text("分钟", color = Lamp.copy(alpha = 0.8f), fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text("专注完成 · 手机已恢复正常", color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.Medium)
                if (closingQuote != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        closingQuote.text,
                        fontFamily = FontFamily.Serif,
                        color = TextDim,
                        fontSize = 14.5.sp,
                        lineHeight = 22.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 520.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(28.dp))
        PillButton("离开自习室", Lamp, onLeave)
    }
}
