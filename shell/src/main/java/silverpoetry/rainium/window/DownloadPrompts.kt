package silverpoetry.rainium.window

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.BrowsingMode
import silverpoetry.rainium.browser.DownloadName
import silverpoetry.rainium.design.*
import silverpoetry.rainium.platform.DownloadFolders
import silverpoetry.rainium.platform.DownloadNotifications as Notices
import java.util.function.BiConsumer

internal class SavePrompt(val kind: String, val name: String, val bytes: Long,
                          val locations: List<String>, val selected: Int, val privateMode: Boolean,
                          val reply: BiConsumer<Int, String>)

@Composable
internal fun DownloadPrompts(actions: BrowserActions, mode: BrowsingMode) {
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val request = actions.savePrompt
    if (request != null) {
        key(request) {
            SaveDialog(request) { index, name -> actions.answer(request, index, name) }
        }
    } else if (actions.askNotices) {
        LaunchedEffect(mode) {
            actions.askNotices = false
            if (mode == BrowsingMode.REGULAR && Notices.shouldAsk(context)) {
                Notices.requested(context)
                permission.launch(Notices.PERMISSION)
            }
        }
    }
}

@Composable
private fun SaveDialog(request: SavePrompt, reply: (Int, String) -> Unit) {
    val context = LocalContext.current
    val editable = request.locations.isNotEmpty()
    val open = request.kind == "open"
    var name by remember { mutableStateOf(request.name) }
    var selected by remember { mutableIntStateOf(request.selected) }
    val valid = !editable || DownloadName.valid(request.name, name)
    val title = when (request.kind) {
        "conflict", "duplicate" -> "文件已存在"
        "running" -> "文件正在下载"
        "long" -> "文件名过长"
        "full" -> "存储空间不足"
        "missing" -> "下载位置不可用"
        "open" -> "打开 PDF 文件？"
        else -> "下载文件"
    }
    val explanation = when (request.kind) {
        "conflict", "duplicate" -> "保留已有文件，另存一份副本。"
        "running" -> "已有相同任务，继续会再下载一份。"
        "open" -> "将交给" + request.name.ifBlank { "其他应用" } + "打开。仅打开你信任的文件。"
        "full", "missing" -> "请选择其他可用位置。"
        else -> null
    }
    fun cancel() = reply(-1, "")
    BrowserDialog(::cancel, title = { Text(title) }, bodyScrolls = true, text = {
        Column(Modifier.fillMaxWidth().browserVerticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (explanation != null) Text(explanation, style = MaterialTheme.typography.bodyMedium)
            if (request.privateMode && !open) Text("退出无痕模式后，文件仍会保留在设备上。",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (editable) {
                BrowserField(name, { name = it }, singleLine = true, label = "文件名",
                    modifier = Modifier.fillMaxWidth(), isError = !valid, supportingText = {
                        Text(if (!valid) "请缩短名称、移除特殊字符并保留原扩展名"
                            else if (request.bytes > 0) Formatter.formatFileSize(context, request.bytes) else "文件大小未知")
                    })
                val folder = remember { DownloadFolders.current(context).label }
                DialogGroup {
                    Column(Modifier.selectableGroup()) {
                        request.locations.forEachIndexed { index, path ->
                            DialogChoice(path, selected == index, if (path == "内部存储") folder else null) { selected = index }
                        }
                    }
                }
            } else if (!open) {
                Text(name, style = MaterialTheme.typography.bodyLarge)
                if (request.bytes > 0) Text(Formatter.formatFileSize(context, request.bytes))
            }
        }
    }, confirmButton = {
        Action({ reply(selected, name) }, prominent = true, enabled = valid) {
            Text(when (request.kind) {
                "open" -> "打开一次"
                "conflict", "duplicate", "running" -> "保存副本"
                else -> "下载"
            })
        }
    }, dismissButton = { Action(::cancel) { Text("取消") } })
}
