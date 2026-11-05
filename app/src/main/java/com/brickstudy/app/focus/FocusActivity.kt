package com.brickstudy.app.focus

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.brickstudy.app.ui.TodoList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Lamp = Color(0xFFF0B54A)
private val LampDim = Color(0x33F0B54A)
private val Dim = Color(0xFFB0B4B6)
private val Faint = Color(0xFF3A3F42)
private val RedPen = Color(0xFFE5675B)
private val GlassFill = Color(0x66101418)
private val GlassLine = Color(0x2EFFFFFF)
private val TextMain = Color(0xFFF4F1EC)
private val TextDim = Color(0xB3F4F1EC)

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
                FocusScreen(onLeave = {
                    FocusController.clearFinished()
                    finish()
                })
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
    val label: String = "",
    val remaining: Long = 0,
    val paused: Boolean = false,
    val pauseLeft: Long = 0,
    val rootMode: Boolean = false,
    val phase: FocusController.Phase = FocusController.Phase(false, 1, 1, 0, 1),
    val focused: Long = 0,
    val sceneId: String = "rain",
)

private fun snapOf(store: SessionStore, now: Long) = Snap(
    active = store.active, label = store.label, remaining = store.remainingMs(now),
    paused = store.paused, pauseLeft = (store.pauseEndsAt - now).coerceAtLeast(0), rootMode = store.rootMode,
    phase = FocusController.phaseOf(store, now), focused = FocusController.focusedMsOf(store, now),
    sceneId = store.sceneId,
)

private data class AppEntry(val pkg: String, val label: String, val icon: Bitmap?)

/** 场景上的半透明玻璃卡片 */
@Composable
private fun Glass(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(22.dp)).background(GlassFill)
            .border(1.dp, GlassLine, RoundedCornerShape(22.dp)).padding(18.dp),
        content = content
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FocusScreen(onLeave: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { Prefs(ctx) }
    val store = remember { SessionStore(ctx) }
    var snap by remember { mutableStateOf(snapOf(store, System.currentTimeMillis())) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var unlocking by remember { mutableStateOf(false) }
    var immersive by remember { mutableStateOf(false) }
    var touchTick by remember { mutableIntStateOf(0) }
    var toast by remember { mutableStateOf("") }
    val finished by FocusController.finished.collectAsState()
    val status by FocusController.status.collectAsState()
    val imeVisible = WindowInsets.isImeVisible

    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            snap = snapOf(store, now)
            if (store.active) FocusController.tick(ctx)
            delay(250)
        }
    }
    LaunchedEffect(toast) {
        if (toast.isNotEmpty()) { delay(2500); toast = "" }
    }
    // 30 秒没碰屏幕就自动进入沉浸模式
    LaunchedEffect(immersive, touchTick, unlocking, imeVisible) {
        if (!immersive && !unlocking && !imeVisible && snap.active) {
            delay(30_000)
            immersive = true
        }
    }

    var apps by remember { mutableStateOf(emptyList<AppEntry>()) }
    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            prefs.whitelist.mapNotNull { p ->
                runCatching {
                    val ai = pm.getApplicationInfo(p, 0)
                    AppEntry(p, pm.getApplicationLabel(ai).toString(),
                        runCatching { pm.getApplicationIcon(ai).toBitmap(96, 96) }.getOrNull())
                }.getOrNull()
            }.sortedBy { it.label }
        }
    }

    val scene = Scenes.get(snap.sceneId)
    val photo = remember(scene.id) { Scenes.photo(ctx, scene.id) }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) { awaitPointerEvent(PointerEventPass.Initial); touchTick++ }
                }
            }
    ) {
        SceneBackground(scene, Modifier.fillMaxSize(), photo = photo, animated = prefs.animatedScene)

        when {
            finished != null -> Scrim { FinishedPage(finished!!, onLeave) }
            !snap.active && status.isEmpty() -> Scrim { FinishedPage(FocusController.Finished(0, false), onLeave, idle = true) }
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
                    }
                )
            }
            else -> {
                AnimatedVisibility(immersive, enter = fadeIn(), exit = fadeOut()) {
                    Box(
                        Modifier.fillMaxSize().clickable(
                            interactionSource = remember { MutableInteractionSource() }, indication = null
                        ) { immersive = false }
                    ) {
                        MiniTimer(
                            snap, scene,
                            Modifier.align(Alignment.BottomStart).windowInsetsPadding(WindowInsets.displayCutout).padding(28.dp)
                        )
                    }
                }
                AnimatedVisibility(!immersive, enter = fadeIn(), exit = fadeOut()) {
                    FullUi(
                        snap = snap, now = now, prefs = prefs, scene = scene, apps = apps,
                        onImmersive = { immersive = true },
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
                    )
                }
            }
        }

        if (status.isNotEmpty()) {
            Box(
                Modifier.fillMaxSize().background(Color(0xD9000000)),
                contentAlignment = Alignment.Center
            ) { Text(status, color = Lamp, fontSize = 18.sp) }
        }
        if (toast.isNotEmpty()) {
            Text(
                toast, color = Color.White, fontSize = 14.sp,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 150.dp)
                    .background(Color(0xCC1A1D20), RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun Scrim(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0xD0000000)).windowInsetsPadding(WindowInsets.displayCutout)) { content() }
}

private fun phaseStatus(s: Snap) = when {
    s.paused -> "暂停中"
    s.phase.isBreak -> "休息中"
    else -> "专注中"
}

/** 沉浸模式：只剩左下角一张小卡片 */
@Composable
private fun MiniTimer(s: Snap, scene: Scene, modifier: Modifier) {
    Glass(modifier.widthIn(min = 160.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("第 ${s.phase.round}/${s.phase.rounds} 轮", color = TextDim, fontSize = 11.sp)
            Box(Modifier.padding(start = 8.dp).size(6.dp).background(if (s.phase.isBreak) Dim else scene.accent, CircleShape))
            Text(phaseStatus(s), color = TextDim, fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp))
        }
        Text(FocusService.fmt(s.phase.phaseRemaining), color = TextMain, fontSize = 40.sp, fontWeight = FontWeight.Light)
        Text(scene.name, color = TextDim, fontSize = 11.sp)
    }
}

@Composable
private fun FullUi(
    snap: Snap, now: Long, prefs: Prefs, scene: Scene, apps: List<AppEntry>,
    onImmersive: () -> Unit, onPause: () -> Unit, onUnlock: () -> Unit,
    onLaunch: (String) -> Unit, onDial: () -> Unit,
) {
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val date = remember(now / 60_000) { SimpleDateFormat("M月d日 EEEE HH:mm", Locale.CHINA).format(Date(now)) }

    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout).imePadding()
            .padding(horizontal = 24.dp, vertical = 22.dp)
    ) {
        // —— 顶栏 ——
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("黑砖自习室", color = TextMain, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                Text(listOfNotNull(date, examLine(prefs, now)).joinToString("　"), color = TextDim, fontSize = 12.sp)
            }
            GlassPill("沉浸", onImmersive)
        }
        Spacer(Modifier.height(18.dp))

        if (landscape) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1.1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom) {
                    Text("开启你的${scene.name}自习室", color = TextMain, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
                    Text(scene.desc, color = TextDim, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))
                    TimerCard(snap, scene, Modifier.widthIn(max = 380.dp))
                }
                Spacer(Modifier.width(20.dp))
                Glass(Modifier.weight(0.9f).verticalScroll(rememberScrollState())) {
                    TodoList(TextMain, TextDim, scene.accent, GlassLine, maxItems = 6)
                }
            }
        } else {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Bottom) {
                Spacer(Modifier.height(40.dp))
                Text("开启你的${scene.name}自习室", color = TextMain, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
                Text(scene.desc, color = TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
                TimerCard(snap, scene, Modifier.fillMaxWidth())
                Spacer(Modifier.height(14.dp))
                Glass(Modifier.fillMaxWidth()) { TodoList(TextMain, TextDim, scene.accent, GlassLine, maxItems = 5) }
            }
        }

        Spacer(Modifier.height(14.dp))
        ControlBar(snap, prefs, scene, apps, onPause, onUnlock, onLaunch, onDial)
    }
}

@Composable
private fun TimerCard(s: Snap, scene: Scene, modifier: Modifier) {
    Glass(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("第 ${s.phase.round}/${s.phase.rounds} 轮", color = TextDim, fontSize = 12.sp)
            Row(
                Modifier.padding(start = 10.dp).background(Color(0x22FFFFFF), RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(6.dp).background(if (s.phase.isBreak || s.paused) Dim else scene.accent, CircleShape))
                Text(phaseStatus(s), color = TextDim, fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp))
            }
        }
        Text(
            FocusService.fmt(s.phase.phaseRemaining), color = TextMain,
            fontSize = 64.sp, fontWeight = FontWeight.ExtraLight
        )
        // 当前阶段进度
        val p = 1f - (s.phase.phaseRemaining.toFloat() / s.phase.phaseTotal.coerceAtLeast(1)).coerceIn(0f, 1f)
        Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x26FFFFFF))) {
            Box(Modifier.fillMaxWidth(p).height(3.dp).background(if (s.phase.isBreak) Dim else scene.accent))
        }
        Spacer(Modifier.height(10.dp))
        val sub = when {
            s.paused -> "${FocusService.fmt(s.pauseLeft)} 后自动继续"
            s.phase.isBreak -> "起来走走，看看远处，${FocusService.fmt(s.phase.phaseRemaining)} 后开始第 ${s.phase.round + 1} 轮"
            else -> s.label.ifBlank { "专注当下这一题" }
        }
        Text(sub, color = TextDim, fontSize = 13.sp)
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatChip("已专注", "${s.focused / 60_000} 分钟")
            StatChip("全部剩余", FocusService.fmt(s.remaining))
        }
    }
}

@Composable
private fun StatChip(label: String, value: String) {
    Column(
        Modifier.background(Color(0x1FFFFFFF), RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(label, color = TextDim, fontSize = 10.sp)
        Text(value, color = TextMain, fontSize = 13.sp)
    }
}

@Composable
private fun ControlBar(
    snap: Snap, prefs: Prefs, scene: Scene, apps: List<AppEntry>,
    onPause: () -> Unit, onUnlock: () -> Unit, onLaunch: (String) -> Unit, onDial: () -> Unit,
) {
    var ambient by remember { mutableStateOf(SoundEngine.currentType) }
    var vol by remember { mutableFloatStateOf(prefs.ambientVolume) }
    var musicOn by remember { mutableStateOf(MusicPlayer.playing) }
    val ctx = LocalContext.current

    Glass(Modifier.fillMaxWidth()) {
        if (apps.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                apps.forEach { a ->
                    Column(
                        Modifier.width(58.dp).clickable { onLaunch(a.pkg) },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (a.icon != null) Image(a.icon.asImageBitmap(), a.label, Modifier.size(38.dp))
                        else Box(Modifier.size(38.dp).background(Faint, CircleShape))
                        Text(a.label, color = TextDim, fontSize = 10.sp, maxLines = 1)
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
                    vol = it; SoundEngine.volume = it; MusicPlayer.setVolume(it * 0.8f)
                },
                onValueChangeFinished = { prefs.ambientVolume = vol },
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                colors = SliderDefaults.colors(thumbColor = scene.accent, activeTrackColor = scene.accent,
                    inactiveTrackColor = Color(0x33FFFFFF)),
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
            GlassPill(if (snap.paused) "继续" else "暂停 ${prefs.pausesLeft()}", onPause, Modifier.weight(1f))
            GlassPill("拨号", onDial, Modifier.weight(1f))
            GlassPill("解锁 ${prefs.unlocksLeft()}", onUnlock, Modifier.weight(1f), color = RedPen)
        }
        if (!snap.rootMode) {
            Text("未获取 Root，当前只是计时模式", color = TextDim, fontSize = 11.sp,
                modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun GlassPill(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = TextMain) {
    Text(
        text, color = color, fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(20.dp)).background(Color(0x1FFFFFFF))
            .border(1.dp, GlassLine, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 9.dp)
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
        text, color = color, fontSize = 15.sp,
        modifier = Modifier
            .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp)
    )
}

/** 紧急解锁：三个问题，每题至少写够字数，最后再冷静 10 秒 */
@Composable
private fun UnlockFlow(
    remaining: Long, unlocksLeft: Int, minChars: Int,
    onCancel: () -> Unit, onConfirm: (String, String, String) -> Unit,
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
            while (cooldown > 0) { delay(1000); cooldown-- }
        }
    }

    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 48.dp)
    ) {
        Text("紧急解锁", color = RedPen, fontSize = 22.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(6.dp))
        Text("今天还能解锁 $unlocksLeft 次。解锁会直接结束本次自习，并记录你的回答。",
            color = Dim, fontSize = 13.sp)
        Spacer(Modifier.height(32.dp))

        if (step < 3) {
            Text("${step + 1} / 3", color = Dim, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            Text(questions[step], color = Color.White, fontSize = 20.sp, lineHeight = 30.sp)
            Spacer(Modifier.height(20.dp))
            OutlinedTextField(
                value = input, onValueChange = { input = it },
                modifier = Modifier.fillMaxWidth().height(140.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                    focusedBorderColor = Lamp, unfocusedBorderColor = Faint, cursorColor = Lamp,
                ),
            )
            val len = input.trim().length
            Text(
                if (len < minChars) "至少写 $minChars 个字（$len/$minChars）" else "可以继续了",
                color = if (len < minChars) Dim else Lamp, fontSize = 12.sp,
                modifier = Modifier.padding(top = 6.dp)
            )
            Spacer(Modifier.height(28.dp))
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
                Text("${i + 1}. $a", color = Color.White, fontSize = 15.sp,
                    modifier = Modifier.padding(top = 8.dp))
            }
            Spacer(Modifier.height(32.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                PillButton("我不解锁了", Lamp, onCancel)
                PillButton(
                    if (cooldown > 0) "确认解锁（$cooldown）" else "确认解锁",
                    if (cooldown > 0) Faint else RedPen
                ) {
                    if (cooldown <= 0) onConfirm(answers[0], answers[1], answers[2])
                }
            }
        }
    }
}

@Composable
private fun FinishedPage(f: FocusController.Finished, onLeave: () -> Unit, idle: Boolean = false) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        when {
            idle -> Text("现在没有进行中的自习", color = Dim, fontSize = 18.sp)
            f.unlocked -> {
                Text("已解锁", color = RedPen, fontSize = 28.sp)
                Spacer(Modifier.height(12.dp))
                Text("这次专注了 ${f.minutes} 分钟。你的解锁理由已经记下来了。",
                    color = Dim, fontSize = 15.sp, textAlign = TextAlign.Center)
            }
            else -> {
                Box(Modifier.size(120.dp).background(LampDim, CircleShape), contentAlignment = Alignment.Center) {
                    Text("${f.minutes}", color = Lamp, fontSize = 44.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(16.dp))
                Text("完成 ${f.minutes} 分钟专注", color = Color.White, fontSize = 22.sp)
                Spacer(Modifier.height(8.dp))
                Text("手机已经恢复正常", color = Dim, fontSize = 14.sp)
            }
        }
        Spacer(Modifier.height(40.dp))
        PillButton("离开自习室", Lamp, onLeave)
    }
}
