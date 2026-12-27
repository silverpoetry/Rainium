package silverpoetry.rainium.window

import silverpoetry.rainium.design.browserVerticalScroll
import silverpoetry.rainium.design.DialogChoice
import silverpoetry.rainium.design.DialogGroup
import silverpoetry.rainium.design.DialogLink
import silverpoetry.rainium.design.BrowserField
import silverpoetry.rainium.design.BrowserDialog
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import silverpoetry.rainium.browser.DownloadFolder
import silverpoetry.rainium.platform.DownloadFolders

@Composable
fun DownloadLocations(folders: DownloadFolders, current: DownloadFolder,
    onChange: (DownloadFolder) -> Unit, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    var choices by remember { mutableStateOf(DownloadFolders.Choices(current, listOf(current))) }
    var error by remember { mutableStateOf<String?>(null) }
    var writing by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf<String?>(null) }
    suspend fun perform(action: () -> DownloadFolders.Choices) {
        writing = true
        try {
            choices = withContext(Dispatchers.IO) { action() }
            onChange(choices.selected)
            error = null
        } catch (_: IllegalArgumentException) {
            error = "最多保留 32 个位置，请先移除不用的位置。"
        } catch (_: IllegalStateException) {
            error = "无法保存位置，请检查可用空间。"
        } finally { writing = false }
    }
    LaunchedEffect(folders) { perform(folders::read) }
    fun select(folder: DownloadFolder) {
        if (writing) return
        scope.launch {
            perform { folders.select(folder) }
            if (error == null) name = null
        }
    }

    // Only use the chosen relative name. No persistent tree grant or all-files access is needed.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val path = if (uri.authority == "com.android.externalstorage.documents" && DocumentsContract.isTreeUri(uri))
            runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() else null
        val chosen = when {
            path == "primary:Download" -> DownloadFolder.ROOT
            path?.startsWith("primary:Download/") == true -> DownloadFolder.parse(path.removePrefix("primary:Download/"))
            else -> null
        }
        if (chosen != null) select(chosen) else error = "请选择本机 Download 里的文件夹。其他位置可用文件菜单里的“另存为”。"
    }

    BrowserDialog(onDismissRequest = { if (!writing) { if (name != null) name = null else close() } },
        title = { Text(if (name == null) "下载位置" else "添加文件夹") },
        bodyScrolls = true, text = {
            Column(Modifier.fillMaxWidth().browserVerticalScroll(rememberScrollState())) {
                if (name == null) {
                    Text("只影响新下载，已有文件和任务不变", Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(14.dp))
                    DialogGroup {
                        Column(Modifier.fillMaxWidth().selectableGroup()) {
                            for (location in choices.entries) key(location) {
                                val selected = location == choices.selected
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.weight(1f)) {
                                        DialogChoice(location.label, selected, enabled = !writing) { select(location) }
                                    }
                                    if (!selected && location != DownloadFolder.ROOT) {
                                        IconButton(
                                            onClick = { scope.launch { perform { folders.forget(location) } } },
                                            enabled = !writing,
                                        ) {
                                            Icon(Icons.Outlined.RemoveCircleOutline, "移除位置 " + location.label,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    DialogGroup {
                        DialogLink("添加子文件夹", Icons.Outlined.CreateNewFolder, !writing) {
                            name = ""
                            error = null
                        }
                        DialogLink("选择已有文件夹", Icons.Outlined.FolderOpen, !writing) {
                            try {
                                picker.launch(DocumentsContract.buildDocumentUri(
                                    "com.android.externalstorage.documents", "primary:Download"))
                            } catch (_: android.content.ActivityNotFoundException) {
                                error = "无法打开文件选择器，请手动添加子文件夹。"
                            } catch (_: SecurityException) { error = "系统拒绝了文件选择请求。" }
                        }
                    }
                    if (choices.entries.size > 1) Text("移除位置不会删除文件。",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    val text = name.orEmpty()
                    val invalid = text.isNotEmpty() && DownloadFolder.parse(text) == null
                    BrowserField(text, { name = it.take(180); error = null },
                        singleLine = true, prefix = { Text("Download/") }, label = "文件夹名称",
                        modifier = Modifier.fillMaxWidth(), isError = invalid,
                        supportingText = { Text(if (invalid) "请检查层级和特殊字符" else "可用 / 分层，首次保存文件时创建") })
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            if (name != null) {
                val child = name?.let(DownloadFolder::parse)
                Action(onClick = { child?.let(::select) }, prominent = true,
                    enabled = !writing && child != null && child != DownloadFolder.ROOT) { Text("添加并使用") }
            }
        }, dismissButton = {
            if (name == null) Action(close, enabled = !writing) { Text("关闭") }
            else Action({ name = null; error = null }, enabled = !writing) { Text("取消") }
        })
}
