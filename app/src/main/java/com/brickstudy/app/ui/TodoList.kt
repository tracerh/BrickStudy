package com.brickstudy.app.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.brickstudy.app.data.AppDatabase
import com.brickstudy.app.data.Todo
import com.brickstudy.app.review.Scheduler
import kotlinx.coroutines.launch

/**
 * 今日待办。首页（浅色）和自习室（场景上的玻璃卡片）共用，颜色由调用方传入。
 * 没做完的会自动顺延到第二天。
 */
@Composable
fun TodoList(
    textColor: Color,
    dimColor: Color,
    accent: Color,
    lineColor: Color,
    modifier: Modifier = Modifier,
    maxItems: Int = 8,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = remember { AppDatabase.get(ctx).todos() }
    val today = remember { Scheduler.dayStart(System.currentTimeMillis(), 0) }
    val todos by remember { dao.observeToday(today) }.collectAsState(initial = emptyList())
    var input by remember { mutableStateOf("") }

    fun add() {
        val t = input.trim()
        if (t.isEmpty()) return
        input = ""
        scope.launch { dao.insert(Todo(text = t, day = today)) }
    }

    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("今日待办", color = textColor, fontSize = 16.sp, modifier = Modifier.weight(1f))
            Text("还剩 ${todos.count { !it.done }} 项", color = dimColor, fontSize = 12.sp)
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp)
                .border(1.dp, lineColor, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1f)) {
                if (input.isEmpty()) Text("添加任务", color = dimColor, fontSize = 14.sp)
                BasicTextField(
                    value = input, onValueChange = { input = it }, singleLine = true,
                    textStyle = TextStyle(color = textColor, fontSize = 14.sp),
                    cursorBrush = SolidColor(accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { add() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Text("＋", color = accent, fontSize = 18.sp, modifier = Modifier.clickable { add() }.padding(start = 10.dp))
        }
        todos.take(maxItems).forEach { t ->
            Row(
                Modifier.fillMaxWidth().clickable { scope.launch { dao.update(t.copy(done = !t.done)) } }
                    .padding(vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(18.dp).border(1.5.dp, if (t.done) accent else dimColor, RoundedCornerShape(5.dp)),
                    contentAlignment = Alignment.Center
                ) { if (t.done) Text("✓", color = accent, fontSize = 12.sp) }
                Text(
                    t.text, color = if (t.done) dimColor else textColor, fontSize = 14.sp,
                    textDecoration = if (t.done) TextDecoration.LineThrough else null,
                    modifier = Modifier.weight(1f).padding(start = 10.dp), maxLines = 2
                )
                if (t.day < today && !t.done) Text("顺延", color = dimColor, fontSize = 11.sp)
                Text("×", color = dimColor, fontSize = 16.sp,
                    modifier = Modifier.clickable { scope.launch { dao.delete(t.id) } }.padding(start = 10.dp))
            }
        }
        if (todos.size > maxItems) Text("还有 ${todos.size - maxItems} 项……", color = dimColor, fontSize = 12.sp)
    }
}
