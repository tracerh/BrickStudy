package com.brickstudy.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.brickstudy.app.data.AppDatabase
import com.brickstudy.app.data.Todo
import com.brickstudy.app.review.Scheduler
import kotlinx.coroutines.launch

/**
 * 今日待办。首页（浅色）和自习室（暗色控制台）共用，颜色由调用方传入。
 * 没做完的会自动顺延到第二天。
 */
@Composable
fun TodoList(
    textColor: Color,
    dimColor: Color,
    accent: Color,
    lineColor: Color,
    modifier: Modifier = Modifier,
    maxItems: Int = 10,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = remember { AppDatabase.get(ctx).todos() }
    val resumeTick = rememberResumeTick()
    val today = remember(resumeTick) { Scheduler.dayStart(System.currentTimeMillis(), 0) }
    val todos by remember(today) { dao.observeToday(today) }.collectAsState(initial = emptyList())
    var input by remember { mutableStateOf("") }

    val doneCount = todos.count { it.done }
    val leftCount = todos.size - doneCount

    fun add() {
        val t = input.trim()
        if (t.isEmpty()) return
        input = ""
        scope.launch { dao.insert(Todo(text = t, day = today)) }
    }

    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "今日待办",
                color = textColor,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            if (doneCount > 0) {
                Text(
                    "清理已完成",
                    color = accent,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clickable { scope.launch { dao.clearCompleted() } }
                        .padding(end = 10.dp),
                )
            }
            Text(
                if (todos.isEmpty()) "0 项" else "剩 $leftCount / ${todos.size}",
                color = dimColor,
                fontSize = 12.sp,
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 10.dp, bottom = 4.dp)
                .clip(RoundedCornerShape(10.dp))
                .border(1.dp, lineColor, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                if (input.isEmpty()) Text("写下今天要完成的小目标…", color = dimColor, fontSize = 13.5.sp)
                BasicTextField(
                    value = input,
                    onValueChange = { input = it },
                    singleLine = true,
                    textStyle = TextStyle(color = textColor, fontSize = 14.sp),
                    cursorBrush = SolidColor(accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { add() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Text(
                "添加",
                color = if (input.isBlank()) dimColor else accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.clickable(enabled = input.isNotBlank()) { add() }.padding(start = 10.dp),
            )
        }
        if (todos.isEmpty()) {
            Text(
                "没有待办事项，保持轻装上阵。",
                color = dimColor,
                fontSize = 12.5.sp,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        todos.take(maxItems).forEach { t ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { scope.launch { dao.update(t.copy(done = !t.done)) } }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier
                        .size(19.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (t.done) accent.copy(alpha = 0.16f) else Color.Transparent)
                        .border(1.5.dp, if (t.done) accent else dimColor, RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (t.done) Text("✓", color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    t.text,
                    color = if (t.done) dimColor else textColor,
                    fontSize = 14.sp,
                    textDecoration = if (t.done) TextDecoration.LineThrough else null,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                )
                if (t.day < today && !t.done) {
                    Text(
                        "顺延",
                        color = accent,
                        fontSize = 10.5.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(accent.copy(alpha = 0.12f))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
                Text(
                    "×",
                    color = dimColor,
                    fontSize = 16.sp,
                    modifier = Modifier.clickable { scope.launch { dao.delete(t.id) } }.padding(horizontal = 4.dp),
                )
            }
        }
        if (todos.size > maxItems) {
            Text("还有 ${todos.size - maxItems} 项未显示", color = dimColor, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}
