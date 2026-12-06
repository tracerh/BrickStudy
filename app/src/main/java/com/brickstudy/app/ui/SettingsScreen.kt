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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.navigation.NavHostController
import com.brickstudy.app.ai.AiRegistry
import com.brickstudy.app.data.AppDatabase
import com.brickstudy.app.data.Prefs
import com.brickstudy.app.data.SessionStore
import com.brickstudy.app.focus.Lockdown
import com.brickstudy.app.focus.RootShell
import com.brickstudy.app.review.ReviewReminder
import com.brickstudy.app.review.Scheduler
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
    // 改设置后触发重组
    var tick by remember { mutableIntStateOf(0) }
    fun bump() { tick++ }
    var message by remember { mutableStateOf("") }
    var rooted by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(Unit) { rooted = withContext(Dispatchers.IO) { RootShell.isRooted(force = true) } }

    Screen(title = "设置", onBack = { nav.popBackStack() }) { pad ->
        val version = tick  // 读一下，改设置时这一页会刷新
        Column(
            Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            if (locked) {
                Text("自习进行中，自习室相关设置已锁定。", color = RedPen, modifier = Modifier.padding(top = 8.dp))
            }
            if (message.isNotEmpty()) {
                Text(message, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
            }

            // ———— 复习 ————
            SectionTitle("复习算法")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("EB" to "固定艾宾浩斯", "SM2" to "自适应").forEach { (key, name) ->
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
                                    message = "已切换，重新安排了 $n 道题的复习时间"
                                }
                            }
                        },
                        label = { Text(name) }
                    )
                }
            }
            Text(
                if (prefs.algorithm == "EB") "按 1、2、4、7、15、30 天的间隔复习，选「忘了」会从头开始。"
                else "根据每次「忘了/模糊/记得/很熟」自动拉长或缩短间隔，越熟隔得越久。",
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
            )

            SettingRow("每天提醒时间", "%02d:%02d".format(prefs.reminderHour, prefs.reminderMinute)) {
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

            SectionTitle("科目")
            var newSubject by remember { mutableStateOf("") }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                prefs.subjects.forEach { s ->
                    FilterChip(
                        selected = false,
                        onClick = { if (prefs.subjects.size > 1) { prefs.subjects = prefs.subjects - s; bump() } },
                        label = { Text("$s ×") }
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(newSubject, { newSubject = it }, Modifier.weight(1f),
                    singleLine = true, placeholder = { Text("添加科目") })
                TextButton(onClick = {
                    val s = newSubject.trim()
                    if (s.isNotEmpty() && s !in prefs.subjects && !s.contains('|')) {
                        prefs.subjects = prefs.subjects + s; newSubject = ""; bump()
                    }
                }) { Text("添加") }
            }

            SectionTitle("考试倒计时")
            var examName by remember { mutableStateOf(prefs.examName) }
            OutlinedTextField(examName, { examName = it; prefs.examName = it.trim() }, Modifier.fillMaxWidth(),
                singleLine = true, label = { Text("考试名称，例如 高考") })
            SettingRow(
                "考试日期",
                if (prefs.examDate > 0) SimpleDateFormat("yyyy年M月d日", Locale.CHINA).format(Date(prefs.examDate)) else "未设置"
            ) {
                val c = Calendar.getInstance().apply { if (prefs.examDate > 0) timeInMillis = prefs.examDate }
                DatePickerDialog(ctx, { _, y, mo, d ->
                    prefs.examDate = Calendar.getInstance().apply {
                        set(y, mo, d, 9, 0, 0); set(Calendar.MILLISECOND, 0)
                    }.timeInMillis
                    bump()
                }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
            }

            // ———— 自习室 ————
            SectionTitle("自习室")
            Text(
                when (rooted) {
                    null -> "正在检查 Root……"
                    true -> "Root 已授权"
                    false -> "请在 SukiSU 管理器的超级用户列表中为「黑砖自习室」授权，再点重新检测。"
                },
                fontSize = 14.sp
            )
            if (rooted == false) OutlinedButton(onClick = {
                rooted = null
                scope.launch { rooted = withContext(Dispatchers.IO) { RootShell.isRooted(force = true) } }
            }) { Text("重新检测 Root 授权") }
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("黑砖模式", fontWeight = FontWeight.Medium)
                    Text("自习时锁定白名单以外的所有应用、屏蔽通知", fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(prefs.rootLockdown, { prefs.rootLockdown = it; bump() }, enabled = !locked)
            }
            SettingRow("白名单应用", "${prefs.whitelist.size} 个", enabled = !locked) { nav.navigate("whitelist") }
            Stepper("每天解锁额度", prefs.dailyUnlockQuota, 0..10, enabled = !locked, unit = " 次") {
                prefs.dailyUnlockQuota = it; bump()
            }
            Stepper("每天暂停次数", prefs.dailyPauseQuota, 0..10, enabled = !locked, unit = " 次") {
                prefs.dailyPauseQuota = it; bump()
            }
            Stepper("每次暂停时长", prefs.pauseMinutes, 1..30, enabled = !locked, unit = " 分") {
                prefs.pauseMinutes = it; bump()
            }
            Stepper("解锁问题至少写", prefs.reflectMinChars, 0..60, enabled = !locked, unit = " 字") {
                prefs.reflectMinChars = it; bump()
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("开始前展示最近的低级错误", Modifier.weight(1f))
                Switch(prefs.showCarelessBeforeFocus, { prefs.showCarelessBeforeFocus = it; bump() })
            }


            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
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
            Text("如果自习结束后有应用仍然打不开，点「强制恢复所有应用」。",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp))

            SectionTitle("AI 要点总结")
            var token by remember { mutableStateOf(com.brickstudy.app.ai.VisionProvider.token) }
            androidx.compose.material3.OutlinedTextField(value = token, onValueChange = {
                token = it
                com.brickstudy.app.ai.VisionProvider.token = it.trim()
            }, singleLine = true, label = { Text("MiniMax 国内站 API Key") },
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
            Text("密钥仅在本次打开应用期间有效。使用分析、切题或变式时，所选题目会发送给 MiniMax。", fontSize = 14.sp)
            Box(Modifier.padding(bottom = 40.dp))
        }
    }
}

@Composable
private fun SettingRow(title: String, value: String, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, Modifier.weight(1f))
        Text(value, color = MaterialTheme.colorScheme.primary)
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
                    AppItem(p, pm.getApplicationLabel(ai).toString(),
                        runCatching { pm.getApplicationIcon(ai).toBitmap(72, 72) }.getOrNull())
                }.getOrNull()
            }.sortedWith(compareBy({ it.pkg !in prefs.whitelist }, { it.label }))
        }
    }

    Screen(title = "白名单（${selected.size}）", onBack = { nav.popBackStack() }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().padding(horizontal = 16.dp)) {
            Text(
                "自习时只有勾选的应用能打开。拨号、输入法和系统必需组件会自动放行。" +
                    "建议勾选相机（自习时拍错题要用）、词典、网课等学习应用。不要勾选设置和应用商店。",
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (locked) Text("自习进行中，不能修改。", color = RedPen, modifier = Modifier.padding(top = 4.dp))
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(vertical = 8.dp),
                singleLine = true, placeholder = { Text("搜索应用") })
            val list = apps
            if (list == null) {
                Text("正在读取应用列表……")
            } else {
                LazyColumn {
                    items(list.filter { query.isBlank() || it.label.contains(query, true) || it.pkg.contains(query, true) },
                        key = { it.pkg }) { a ->
                        val checked = a.pkg in selected
                        Row(
                            Modifier.fillMaxWidth().clickable(enabled = !locked) {
                                selected = if (checked) selected - a.pkg else selected + a.pkg
                                prefs.whitelist = selected
                            }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (a.icon != null) Image(a.icon.asImageBitmap(), null, Modifier.size(36.dp))
                            else Box(Modifier.size(36.dp))
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(a.label)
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
