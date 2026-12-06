package com.brickstudy.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.brickstudy.app.data.AppDatabase
import com.brickstudy.app.data.StudyFolder
import kotlinx.coroutines.launch

@Composable
internal fun FolderPicker(db: AppDatabase, folders: List<String>, current: String?, browse: Boolean, pick: (String?) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    fun choose(value: String?) { menu = false; pick(value) }
    Box {
        OutlinedButton(onClick = { menu = true }) {
            Text("文件夹 · " + (current?.ifEmpty { "未归档" } ?: if (browse) "全部错题" else "选择目的地"))
        }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem(text = { Text("＋ 新建文件夹") }, onClick = { menu = false; name = ""; creating = true })
            if (browse) DropdownMenuItem(text = { Text("全部错题") }, onClick = { choose(null) })
            DropdownMenuItem(text = { Text("未归档") }, onClick = { choose("") })
            folders.forEach { DropdownMenuItem(text = { Text(it) }, onClick = { choose(it) }) }
        }
    }
    if (creating) {
        val clean = name.trim()
        val duplicate = clean in folders || clean in listOf("全部错题", "未归档")
        AlertDialog(onDismissRequest = { creating = false }, title = { Text("新建错题文件夹") },
            text = { OutlinedTextField(name, { if (it.length <= 60) name = it }, singleLine = true,
                label = { Text("名称，例如圆锥曲线") }, isError = duplicate,
                supportingText = { if (duplicate) Text("这个名称已在使用") }) },
            confirmButton = { TextButton(enabled = clean.isNotEmpty() && !duplicate, onClick = {
                scope.launch { db.mistakes().addFolder(StudyFolder(clean)); creating = false; pick(clean) }
            }) { Text("创建并选用") } },
            dismissButton = { TextButton(onClick = { creating = false }) { Text("取消") } })
    }
}
