package com.brickstudy.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.brickstudy.app.data.AppDatabase
import com.brickstudy.app.review.Scheduler
import com.brickstudy.app.ui.theme.RedPen

/** 低级错误专栏：按类型统计，看看自己最常在哪里翻车 */
@Composable
fun CarelessScreen(nav: NavHostController) {
    val ctx = LocalContext.current
    val db = remember { AppDatabase.get(ctx) }
    val all by remember { db.mistakes().observeCareless() }.collectAsState(initial = emptyList())
    var filter by remember { mutableStateOf<String?>(null) }

    val byType = all.groupingBy { it.carelessType.ifBlank { "其他" } }.eachCount()
        .entries.sortedByDescending { it.value }
    val maxCount = byType.maxOfOrNull { it.value } ?: 1
    val weekAgo = Scheduler.dayStart(System.currentTimeMillis(), -6)
    val thisWeek = all.count { it.createdAt >= weekAgo }
    val shown = all.filter { filter == null || it.carelessType.ifBlank { "其他" } == filter }

    Screen(
        title = "低级错误",
        isTab = true,
        fab = {
            ExtendedFloatingActionButton(
                onClick = { nav.navigate("edit?careless=true") },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("记一笔") },
                containerColor = RedPen, contentColor = Color.White,
            )
        }
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad).fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("${all.size}", fontSize = 44.sp, fontWeight = FontWeight.Light, color = RedPen)
                    Text(" 次低级错误，最近 7 天 $thisWeek 次", modifier = Modifier.padding(bottom = 10.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("会丢的分，其实都是能拿到的分。点类型可以筛选。", fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Gap()
                byType.forEach { (type, count) ->
                    val selected = filter == type
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .clickable { filter = if (selected) null else type }
                            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                            .padding(vertical = 6.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(type, Modifier.width(112.dp), fontSize = 14.sp)
                        Box(Modifier.weight(1f)) {
                            Box(
                                Modifier.fillMaxWidth(count.toFloat() / maxCount).height(12.dp)
                                    .clip(RoundedCornerShape(6.dp)).background(RedPen.copy(alpha = 0.75f))
                            )
                        }
                        Text("$count", Modifier.width(36.dp).padding(start = 8.dp), fontSize = 14.sp)
                    }
                }
                Gap()
            }
            if (all.isEmpty()) {
                item {
                    Text("还没有记录。抄错数、看错条件、涂错卡……每次犯了都记一笔，比多做十道题有用。",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 24.dp))
                }
            }
            items(shown, key = { it.id }) { m -> MistakeRow(m) { nav.navigate("detail/${m.id}") } }
            item { Spacer(Modifier.height(88.dp)) }
        }
    }
}
