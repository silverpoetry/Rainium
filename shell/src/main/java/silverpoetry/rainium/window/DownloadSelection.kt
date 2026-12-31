package silverpoetry.rainium.window

import silverpoetry.rainium.design.browserVerticalScroll
import silverpoetry.rainium.design.BrowserCheckbox
import silverpoetry.rainium.design.BrowserDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.downloads.*

@Composable
internal fun RemoveDownloads(
    batch: TransferSelection,
    cancel: () -> Unit,
    submit: (Boolean) -> Unit,
) {
    var delete by remember(batch) { mutableStateOf(false) }
    val count = batch.items.size
    val hasLoss = batch.active + batch.interrupted > 0
    val destructive = delete || hasLoss
    val label = when {
        delete -> "确认删除"
        hasLoss -> "取消任务并移除"
        else -> "移除记录"
    }
    BrowserDialog(
        onDismissRequest = cancel,
        icon = { Icon(if (destructive) Icons.Outlined.DeleteOutline else Icons.Outlined.ClearAll, null) },
        title = { Text("移除 " + count + " 项下载？") },
        bodyScrolls = true, text = {
            Column(Modifier.fillMaxWidth().browserVerticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (count == 1) Text(fileLabel(batch.items.first().name), maxLines = 2,
                    overflow = TextOverflow.MiddleEllipsis, style = MaterialTheme.typography.titleSmall)
                if (hasLoss) Text(
                    "将取消 " + (batch.active + batch.interrupted) + " 个未完成任务，下载进度也会丢失。",
                    color = MaterialTheme.colorScheme.error)
                if (batch.previous > 0) Text("来自旧版的 " + batch.previous + " 条记录只会移除关联，原文件始终保留。")
                if (batch.complete > 0) {
                    Text(if (delete) "将从设备中删除 " + batch.complete + " 个已保存的文件。"
                        else "已保存的文件会保留在设备上。")
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        .toggleable(delete, role = Role.Checkbox, onValueChange = { delete = it }),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        BrowserCheckbox(delete, null)
                        Text("同时删除已保存的文件")
                    }
                } else if (!hasLoss && batch.previous == 0) Text("只移除下载记录。")
            }
        },
        confirmButton = {
            Action(onClick = { submit(delete) }, destructive = destructive, closeOnClick = true) { Text(label) }
        },
        dismissButton = { Action(onClick = cancel) { Text("取消") } },
    )
}
