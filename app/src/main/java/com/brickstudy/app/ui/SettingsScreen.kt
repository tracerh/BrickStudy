package com.brickstudy.app.ui

import android.app.AlarmManager
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.navigation.NavHostController
import com.brickstudy.app.ai.VisionProvider
import com.brickstudy.app.data.AppDatabase
import com.brickstudy.app.data.Prefs
import com.brickstudy.app.data.SessionStore
import com.brickstudy.app.focus.DeviceCompat
import com.brickstudy.app.focus.Lockdown
import com.brickstudy.app.focus.RootShell
import com.brickstudy.app.review.ReviewReminder
import com.brickstudy.app.review.Scheduler
import com.brickstudy.app.ui.theme.CheckGreen
import com.brickstudy.app.ui.theme.RedPen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(nav: NavHostController) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { Prefs(ctx) }
    val locked = remember { SessionStore(ctx).active }
    val resumeTick = rememberResumeTick()
    val guard = remember(resumeTick) { DeviceCompat.guardStatus(ctx) }
    var tick by remember { mutableIntStateOf(0) }
    fun bump() { tick++ }
    var message by remember { mutableStateOf("") }
    var rooted by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(Unit) { rooted = withContext(Dispatchers.IO) { RootShell.isRooted(force = true) } }

    Screen(title = "设置", onBack = { nav.popBackStack() }) { pad ->
        @Suppress("UNUSED_VARIABLE")
        val version = tick
        Column(
            Modifier
                .padding(pad)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (locked) {
                SurfaceCard(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
                    borderColor = RedPen.copy(alpha = 0.35f),
                    padding = 12.dp,
                ) {
                    Text("自习进行中，自习室管控相关设置已锁定。", color = RedPen, fontSize = 13.5.sp)
                }
            }
            if (message.isNotEmpty()) {
                SurfaceCard(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                    borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f),
                    padding = 12.dp,
                ) {
                    Text(message, color = MaterialTheme.colorScheme.onPrimaryContainer, fontSize = 13.5.sp)
                }
            }

            // ———— 复习设置 ————
            SurfaceCard {
                Text("复习算法与提醒", fontWeight = FontWeight.SemiBold, fontSize = 15.5.sp)
                Gap(10.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("EB" to "固定艾宾浩斯", "SM2" to "SM-2 自适应").forEach { (key, name) ->
                        FilterChip(
                            selected = prefs.algorithm == key,
                            onClick = {
                                if (prefs.algorithm != key) {
                                    prefs.algorithm = key
                                    bump()
                                    scope.launch {
                                        val n = withContext(Dispatchers.IO) {
                                            val dao = AppDatabase.get(ctx).mistakes()
                                            val list = dao.allUnmastered()
                                            list.forEach { dao.update(Scheduler.recompute(it, key)) }
                                            list.size
                                        }
                                        message = "已切换算法，重新安排了 $n 道未掌握错题的复习时间"
                                    }
                                }
                            },
                            label = { Text(name) },
                        )
                    }
                }
                Text(
                    if (prefs.algorithm == "EB") "按 1、2、4、7、15、30 天固定间隔推送，选「忘了」会从第一轮重来。"
                    else "根据每次评分动态拉长或缩短间隔，越熟练的题推得越远。",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Gap(8.dp)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingRow("每天复习提醒", "%02d:%02d".format(prefs.reminderHour, prefs.reminderMinute)) {
                    TimePickerDialog(ctx, { _, h, m ->
                        prefs.reminderHour = h; prefs.reminderMinute = m
                        ReviewReminder.schedule(ctx); bump()
                    }, prefs.reminderHour, prefs.reminderMinute, true).show()
                }
                if (Build.VERSION.SDK_INT >= 31 &&
                    !ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
                ) {
                    TextButton(onClick = {
                        runCatching {
                            ctx.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}")))
                        }
                    }) { Text("提醒可能不准时：去开启「闹钟和提醒」权限") }
                }
            }

            // ———— 科目与考试倒计时 ————
            SurfaceCard {
                Text("科目与考试倒计时", fontWeight = FontWeight.SemiBold, fontSize = 15.5.sp)
                Gap(8.dp)
                var newSubject by remember { mutableStateOf("") }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    prefs.subjects.forEach { s ->
                        FilterChip(
                            selected = false,
                            onClick = { if (prefs.subjects.size > 1) { prefs.subjects = prefs.subjects - s; bump() } },
                            label = { Text("$s ×", fontSize = 13.sp) },
                        )
                    }
                }
                Gap(6.dp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        newSubject, { newSubject = it }, Modifier.weight(1f),
                        singleLine = true, shape = RoundedCornerShape(12.dp),
                        placeholder = { Text("添加自定义科目") },
                    )
                    TextButton(onClick = {
                        val s = newSubject.trim()
                        if (s.isNotEmpty() && s !in prefs.subjects && !s.contains('|')) {
                            prefs.subjects = prefs.subjects + s; newSubject = ""; bump()
                        }
                    }) { Text("添加") }
                }

                Gap(12.dp)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Gap(12.dp)

                var examName by remember { mutableStateOf(prefs.examName) }
                OutlinedTextField(
                    examName, { examName = it; prefs.examName = it.trim() }, Modifier.fillMaxWidth(),
                    singleLine = true, shape = RoundedCornerShape(12.dp),
                    label = { Text("目标考试名称（例如：高考 / 考研 / 期末考）") },
                )
                SettingRow(
                    "目标考试日期",
                    if (prefs.examDate > 0) SimpleDateFormat("yyyy年M月d日", Locale.CHINA).format(Date(prefs.examDate)) else "未设置",
                ) {
                    val c = Calendar.getInstance().apply { if (prefs.examDate > 0) timeInMillis = prefs.examDate }
                    DatePickerDialog(ctx, { _, y, mo, d ->
                        prefs.examDate = Calendar.getInstance().apply {
                            set(y, mo, d, 9, 0, 0); set(Calendar.MILLISECOND, 0)
                        }.timeInMillis
                        bump()
                    }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
                }
                if (prefs.examDate > 0 || prefs.examName.isNotBlank()) {
                    TextButton(onClick = {
                        prefs.examDate = 0L; prefs.examName = ""; examName = ""; bump()
                    }) { Text("清除考试倒计时", color = RedPen, fontSize = 13.sp) }
                }
            }

            // ———— 无 Root 强效守护与多机型适配 ————
            SurfaceCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("无 Root 强效守护与机型适配", fontWeight = FontWeight.SemiBold, fontSize = 15.5.sp, modifier = Modifier.weight(1f))
                    TagPill(
                        text = "${guard.readyCount}/${guard.totalCount} 就绪",
                        containerColor = if (guard.canBlockApps) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = if (guard.canBlockApps) CheckGreen else RedPen,
                    )
                }
                Text(
                    "已识别机型：${DeviceCompat.oem.displayName}",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Text(
                    "未授予 Root 时，通过以下标准系统权限组合可实现「分心应用全屏拦截 + 自动勿扰 + 后台保活」，最大限度保障学习专注。",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Gap(8.dp)
                PermissionRow("使用情况访问", "监测切出非白名单分心应用", guard.usageStats) {
                    DeviceCompat.openUsageStatsSettings(ctx)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                PermissionRow("悬浮窗权限", "弹出全屏拦截罩与白名单倒计时", guard.overlay) {
                    DeviceCompat.openOverlaySettings(ctx)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                PermissionRow("勿扰模式权限", "自习自动屏蔽消息弹窗与提示音", guard.dnd) {
                    DeviceCompat.openDndSettings(ctx)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                PermissionRow("忽略电池优化", "防止长时间专注时后台服务被杀", guard.batteryUnrestricted) {
                    DeviceCompat.openBatteryOptimizationSettings(ctx)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                PermissionRow("精确闹钟权限", "确保倒计时结束与复习提醒准时", guard.exactAlarm) {
                    DeviceCompat.openExactAlarmSettings(ctx)
                }
                Gap(10.dp)
                Text(
                    DeviceCompat.oemGuideTip(),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 18.sp,
                )
                Gap(8.dp)
                OutlinedButton(onClick = { DeviceCompat.openOemBackgroundSettings(ctx) }) {
                    Text("打开本机自启动 / 后台保活设置")
                }
            }

            // ———— 自习室与黑砖控制 ————
            SurfaceCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("自习室与黑砖控制", fontWeight = FontWeight.SemiBold, fontSize = 15.5.sp, modifier = Modifier.weight(1f))
                    TagPill(
                        text = when (rooted) {
                            null -> "检测中…"
                            true -> "Root 已授权"
                            false -> "未获 Root"
                        },
                        containerColor = if (rooted == true) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (rooted == true) CheckGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (rooted == false) {
                    Text(
                        "如需启用强制锁屏黑砖模式，请在 Root 管理器中为「黑砖自习室」授权后重新检测。",
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    Gap(6.dp)
                    OutlinedButton(onClick = {
                        rooted = null
                        scope.launch { rooted = withContext(Dispatchers.IO) { RootShell.isRooted(force = true) } }
                    }) { Text("重新检测 Root 授权") }
                }
                Gap(8.dp)
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("黑砖锁屏模式", fontWeight = FontWeight.Medium, fontSize = 14.5.sp)
                        Text(
                            "自习时锁定白名单以外的应用并屏蔽通知",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(prefs.rootLockdown, { prefs.rootLockdown = it; bump() }, enabled = !locked)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingRow("白名单应用", "${prefs.whitelist.size} 个", enabled = !locked) { nav.navigate("whitelist") }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Gap(4.dp)
                Stepper("每天解锁额度", prefs.dailyUnlockQuota, 0..10, enabled = !locked, unit = " 次") {
                    prefs.dailyUnlockQuota = it; bump()
                }
                Stepper("每天暂停次数", prefs.dailyPauseQuota, 0..10, enabled = !locked, unit = " 次") {
                    prefs.dailyPauseQuota = it; bump()
                }
                Stepper("每次暂停时长", prefs.pauseMinutes, 1..30, enabled = !locked, unit = " 分") {
                    prefs.pauseMinutes = it; bump()
                }
                Stepper("解锁反思最少字数", prefs.reflectMinChars, 0..60, enabled = !locked, unit = " 字") {
                    prefs.reflectMinChars = it; bump()
                }
                Gap(4.dp)
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("开始自习前展示最近低级错误", Modifier.weight(1f), fontSize = 14.5.sp)
                    Switch(prefs.showCarelessBeforeFocus, { prefs.showCarelessBeforeFocus = it; bump() })
                }
                Gap(8.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = rooted == true, onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) { Lockdown.grantSelf(ctx) }
                            message = Lockdown.grantDescription()
                        }
                    }) { Text("一键授权（Root）") }
                    OutlinedButton(enabled = rooted == true && !locked, onClick = {
                        scope.launch {
                            message = withContext(Dispatchers.IO) { Lockdown.restore(ctx) }
                        }
                    }) { Text("强制恢复所有应用") }
                }
                Text(
                    "如果自习异常结束后有应用仍打不开，点「强制恢复所有应用」。",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            // ———— 通用 AI 接口（OpenAI 兼容） ————
            SurfaceCard {
                Text("AI 识图与变式练习（通用接口）", fontWeight = FontWeight.SemiBold, fontSize = 15.5.sp)
                Text(
                    "兼容所有 OpenAI 格式接口（/v1/chat/completions），请选用支持识图的多模态模型。",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
                Gap(8.dp)
                var baseUrl by remember { mutableStateOf(prefs.aiBaseUrl) }
                var model by remember { mutableStateOf(prefs.aiModel) }
                var token by remember { mutableStateOf(VisionProvider.token) }
                var rememberKey by remember { mutableStateOf(prefs.rememberApiKey) }
                var testing by remember { mutableStateOf(false) }
                var testResult by remember { mutableStateOf("") }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VisionProvider.PRESETS.forEach { preset ->
                        FilterChip(
                            selected = baseUrl.trim().equals(preset.baseUrl, true),
                            onClick = {
                                baseUrl = preset.baseUrl
                                model = preset.model
                                prefs.aiBaseUrl = preset.baseUrl
                                prefs.aiModel = preset.model
                                VisionProvider.baseUrl = preset.baseUrl
                                VisionProvider.model = preset.model
                                testResult = ""
                            },
                            label = { Text(preset.label, fontSize = 12.5.sp) },
                        )
                    }
                }
                Gap(8.dp)
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = {
                        baseUrl = it
                        val trimmed = it.trim()
                        prefs.aiBaseUrl = trimmed
                        VisionProvider.baseUrl = trimmed
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true,
                    label = { Text("接口地址（Base URL）") },
                    placeholder = { Text("例如 https://api.openai.com/v1") },
                )
                val resolved = remember(baseUrl) { VisionProvider.resolveEndpoint(baseUrl) }
                if (resolved.isNotBlank()) {
                    Text(
                        "请求地址：$resolved",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 3.dp, start = 4.dp),
                    )
                }
                Gap(8.dp)
                OutlinedTextField(
                    value = model,
                    onValueChange = {
                        model = it
                        val trimmed = it.trim()
                        prefs.aiModel = trimmed
                        VisionProvider.model = trimmed
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true,
                    label = { Text("模型名称（Model）") },
                    placeholder = { Text("例如 gpt-4o-mini / qwen-vl-plus / gemini-2.5-flash") },
                )
                Gap(8.dp)
                OutlinedTextField(
                    value = token,
                    onValueChange = {
                        token = it
                        val trimmed = it.trim()
                        VisionProvider.token = trimmed
                        if (rememberKey) prefs.savedApiKey = trimmed
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true,
                    label = { Text("API Key") },
                    visualTransformation = PasswordVisualTransformation(),
                )
                Gap(8.dp)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("在本机记住 API Key", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            if (rememberKey) "已保存在本机私有存储，下次打开无需重填" else "关闭状态：仅本次打开期间有效，退出后清除",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(rememberKey, {
                        rememberKey = it
                        prefs.rememberApiKey = it
                        prefs.savedApiKey = if (it) token.trim() else ""
                    })
                }
                Gap(6.dp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        enabled = !testing && VisionProvider.available,
                        onClick = {
                            testing = true
                            testResult = ""
                            scope.launch {
                                val r = VisionProvider.testConnection()
                                testResult = r.fold(
                                    onSuccess = { "✓ 连接成功（$model）" },
                                    onFailure = { "✗ ${it.message ?: "连接失败"}" },
                                )
                                testing = false
                            }
                        },
                    ) { Text(if (testing) "测试中…" else "测试接口连接") }
                }
                if (testResult.isNotBlank()) {
                    Text(
                        testResult,
                        fontSize = 12.5.sp,
                        color = if (testResult.startsWith("✓")) CheckGreen else RedPen,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                Text(
                    "使用 AI 要点提炼、整页切题或生成同类变式时，所选题目会发送到你配置的接口地址。",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            // ———— 关于 ————
            SurfaceCard(padding = 14.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("黑砖自习室 · BrickStudy", fontWeight = FontWeight.Medium, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Text("v1.2.1", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    "错题遗忘曲线复习 + 横屏倒计时自习室（Root 黑砖 / 无 Root 强效守护）",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }

            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun PermissionRow(title: String, desc: String, granted: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(desc, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TagPill(
            text = if (granted) "已开启" else "去开启",
            containerColor = if (granted) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer,
            contentColor = if (granted) CheckGreen else RedPen,
        )
    }
}

@Composable
private fun SettingRow(title: String, value: String, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), fontSize = 14.5.sp)
        Text(value, color = MaterialTheme.colorScheme.primary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

// ==================== 白名单 ====================

private data class AppItem(val pkg: String, val label: String, val icon: Bitmap?)

@Composable
fun WhitelistScreen(nav: NavHostController) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val locked = remember { SessionStore(ctx).active }
    var apps by remember { mutableStateOf<List<AppItem>?>(null) }
    var selected by remember { mutableStateOf(prefs.whitelist) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            Lockdown.launchablePackages(ctx).filter { it != ctx.packageName }.mapNotNull { p ->
                runCatching {
                    val ai = pm.getApplicationInfo(p, 0)
                    AppItem(
                        p,
                        pm.getApplicationLabel(ai).toString(),
                        runCatching { pm.getApplicationIcon(ai).toBitmap(72, 72) }.getOrNull(),
                    )
                }.getOrNull()
            }.sortedWith(compareBy({ it.pkg !in prefs.whitelist }, { it.label }))
        }
    }

    Screen(title = "白名单（${selected.size}）", onBack = { nav.popBackStack() }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().padding(horizontal = 16.dp)) {
            Text(
                "自习时只有勾选的应用能打开。拨号、输入法和系统必需组件会自动放行。" +
                    "建议勾选相机（自习时拍错题要用）、词典、网课等学习应用。不要勾选设置和应用商店。",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (locked) Text("自习进行中，不能修改。", color = RedPen, modifier = Modifier.padding(top = 4.dp))
            OutlinedTextField(
                query, { query = it },
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                singleLine = true, shape = RoundedCornerShape(12.dp),
                placeholder = { Text("搜索应用名称或包名") },
            )
            val list = apps
            if (list == null) {
                Text("正在读取应用列表……", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyColumn {
                    items(
                        list.filter { query.isBlank() || it.label.contains(query, true) || it.pkg.contains(query, true) },
                        key = { it.pkg },
                    ) { a ->
                        val checked = a.pkg in selected
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !locked) {
                                    selected = if (checked) selected - a.pkg else selected + a.pkg
                                    prefs.whitelist = selected
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (a.icon != null) Image(a.icon.asImageBitmap(), null, Modifier.size(36.dp))
                            else Box(Modifier.size(36.dp))
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(a.label, fontSize = 14.5.sp)
                                Text(a.pkg, fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
                            }
                            Checkbox(checked, null, enabled = !locked)
                        }
                    }
                }
            }
        }
    }
}
