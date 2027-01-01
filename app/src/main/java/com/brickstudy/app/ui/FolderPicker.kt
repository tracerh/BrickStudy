package com.brickstudy.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.brickstudy.app.data.AppDatabase
import com.brickstudy.app.data.StudyFolder
import com.brickstudy.app.ui.theme.RedPen
import kotlinx.coroutines.launch

@Composable
internal fun FolderPicker(
    db: AppDatabase,
    folders: List<String>,
    current: String?,
    browse: Boolean,
    counts: Map<String, Int> = emptyMap(),
    pick: (String?) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var managing by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun choose(value: String?) {
        menu = false
        pick(value)
    }

    val label = when {
        current == null -> if (browse) "全部文件夹" else "选择文件夹"
        current.isEmpty() -> "未归档"
        else -> current
    }

    Box {
        OutlinedButton(
            onClick = { menu = true },
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Icon(AppIcons.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp)
        }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem(
                text = { Text("＋ 新建文件夹", color = MaterialTheme.colorScheme.primary) },
                onClick = { menu = false; name = ""; creating = true },
            )
            if (browse && folders.isNotEmpty()) {
                DropdownMenuItem(
                    text = { Text("管理文件夹（重命名 / 删除）", fontSize = 13.sp) },
                    onClick = { menu = false; managing = true },
                )
            }
            HorizontalDivider()
            if (browse) {
                val total = counts.values.sum()
                DropdownMenuItem(
                    text = { Text(if (counts.isNotEmpty()) "全部错题 ($total)" else "全部错题") },
                    onClick = { choose(null) },
                )
            }
            val unfiled = counts[""]
            DropdownMenuItem(
                text = { Text(if (unfiled != null) "未归档 ($unfiled)" else "未归档") },
                onClick = { choose("") },
            )
            folders.forEach { f ->
                val c = counts[f]
                DropdownMenuItem(
                    text = { Text(if (c != null) "$f ($c)" else f) },
                    onClick = { choose(f) },
                )
            }
        }
    }

    if (creating) {
        val clean = name.trim()
        val duplicate = clean in folders || clean in listOf("全部错题", "未归档", "全部文件夹")
        AlertDialog(
            onDismissRequest = { creating = false },
            title = { Text("新建错题文件夹") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 60) name = it },
                    singleLine = true,
                    label = { Text("名称，例如圆锥曲线") },
                    isError = duplicate,
                    supportingText = { if (duplicate) Text("这个名称已在使用") },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = clean.isNotEmpty() && !duplicate,
                    onClick = {
                        scope.launch {
                            db.mistakes().addFolder(StudyFolder(clean))
                            creating = false
                            pick(clean)
                        }
                    },
                ) { Text("创建并选用") }
            },
            dismissButton = { TextButton(onClick = { creating = false }) { Text("取消") } },
        )
    }

    if (managing) {
        AlertDialog(
            onDismissRequest = { managing = false },
            title = { Text("管理文件夹") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (folders.isEmpty()) {
                        Text("还没有自定义文件夹", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        folders.forEach { f ->
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "$f (${counts[f] ?: 0})",
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                IconButton(onClick = { name = f; renaming = f }) {
                                    Icon(Icons.Filled.Edit, contentDescription = "重命名", modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { deleting = f }) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = "删除",
                                        tint = RedPen,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { managing = false }) { Text("完成") } },
        )
    }

    renaming?.let { oldName ->
        val clean = name.trim()
        val duplicate = clean != oldName && (clean in folders || clean in listOf("全部错题", "未归档", "全部文件夹"))
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("重命名文件夹") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 60) name = it },
                    singleLine = true,
                    label = { Text("新名称") },
                    isError = duplicate,
                    supportingText = { if (duplicate) Text("这个名称已在使用") },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = clean.isNotEmpty() && !duplicate,
                    onClick = {
                        scope.launch {
                            db.mistakes().renameFolder(oldName, clean)
                            if (current == oldName) pick(clean)
                            renaming = null
                        }
                    },
                ) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("取消") } },
        )
    }

    deleting?.let { target ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除文件夹「$target」？") },
            text = { Text("文件夹里的错题不会被删除，会自动移回「未归档」。") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        db.mistakes().deleteFolder(target)
                        if (current == target) pick(null)
                        deleting = null
                    }
                }) { Text("删除", color = RedPen) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } },
        )
    }
}
