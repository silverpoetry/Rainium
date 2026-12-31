package silverpoetry.rainium.window

import android.text.format.Formatter
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOpen
import kotlinx.coroutines.*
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
                          val warnForFileType: Boolean,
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

// Shared with DownloadDialogBridge.TargetHost. -1 still means cancel.
private const val DOCUMENT_TARGET = -2

@Composable
private fun SaveDialog(request: SavePrompt, reply: (Int, String) -> Unit) {
    val context = LocalContext.current
    val editable = request.locations.isNotEmpty()
    val open = request.kind == "open"
    var name by remember { mutableStateOf(request.name) }
    var selected by remember { mutableIntStateOf(request.selected) }
    val scope = rememberCoroutineScope()
    var folderUri by remember { mutableStateOf<Uri?>(null) }
    var folderLabel by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var writing by remember { mutableStateOf(false) }
    val valid = !writing && (!editable || DownloadName.valid(request.name, name))
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree == null) return@rememberLauncherForActivityResult
        val directory = runCatching {
            require(tree.scheme == "content" && DocumentsContract.isTreeUri(tree))
            DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        }.getOrNull()
        if (directory == null) {
            error = "无法使用此文件夹，请重新选择"
            return@rememberLauncherForActivityResult
        }
        folderUri = directory
        folderLabel = "所选文件夹"
        selected = DOCUMENT_TARGET
        error = null
    }
    LaunchedEffect(folderUri) {
        val uri = folderUri ?: return@LaunchedEffect
        folderLabel = withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME),
                null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull()
        }?.takeIf { it.isNotBlank() } ?: "所选文件夹"
    }
    fun confirm() {
        if (!valid) return
        val parent = folderUri
        if (selected != DOCUMENT_TARGET || parent == null) return reply(selected, name)
        val filename = name
        writing = true
        // Create a fresh document only after confirmation. Never persist the
        // tree grant or change the default destination of other transfers.
        scope.launch {
            val resolver = context.contentResolver
            var created: Uri? = null
            try {
                withContext(Dispatchers.IO) {
                    val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(
                        filename.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"
                    val uri = checkNotNull(DocumentsContract.createDocument(resolver, parent, type, filename))
                    check(uri.scheme == "content" && uri.authority == parent.authority &&
                        DocumentsContract.isDocumentUri(context, uri))
                    created = uri
                    val display = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { if (it.moveToFirst()) it.getString(0) else null }
                    check(display != null && DownloadName.valid(request.name, display))
                }
                ensureActive()
                reply(DOCUMENT_TARGET, checkNotNull(created).toString())
                created = null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "无法在此文件夹创建文件，请更换下载位置"
            } finally {
                val abandoned = created
                if (abandoned != null) withContext(NonCancellable + Dispatchers.IO) {
                    runCatching { DocumentsContract.deleteDocument(resolver, abandoned) }
                }
                writing = false
            }
        }
    }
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
    fun cancel() { if (!writing) reply(-1, "") }
    BrowserDialog(::cancel, title = { Text(title) }, bodyScrolls = true, text = {
        Column(Modifier.fillMaxWidth().browserVerticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (explanation != null) Text(explanation, style = MaterialTheme.typography.bodyMedium)
            if (!open && request.warnForFileType) {
                Text("这类文件可能有风险。请确认来源可信后再下载。",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (request.privateMode && !open) Text("退出无痕模式后，文件仍会保留在设备上。",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (editable) {
                BrowserField(name, { if (!writing) name = it }, singleLine = true, label = "文件名",
                    modifier = Modifier.fillMaxWidth(), isError = !valid, supportingText = {
                        Text(if (!valid) "请缩短名称、移除特殊字符并保留原扩展名"
                            else if (request.bytes > 0) Formatter.formatFileSize(context, request.bytes) else "文件大小未知")
                    })
                val folder = remember { DownloadFolders.current(context).label }
                DialogGroup {
                    Column(Modifier.selectableGroup()) {
                        request.locations.forEachIndexed { index, path ->
                            DialogChoice(path, selected == index, if (path == "内部存储") folder else null,
                                enabled = !writing) { selected = index; error = null }
                        }
                        if (folderUri != null) DialogChoice(folderLabel, selected == DOCUMENT_TARGET, "仅此次下载",
                            enabled = !writing) { selected = DOCUMENT_TARGET }
                        if (request.kind != "managed") DialogLink("另选文件夹", Icons.Outlined.FolderOpen, !writing) {
                            try {
                                picker.launch(null)
                            } catch (_: android.content.ActivityNotFoundException) {
                                error = "无法打开系统文件选择器"
                            } catch (_: SecurityException) {
                                error = "系统不允许选择这个位置"
                            }
                        }
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            } else if (!open) {
                Text(name, style = MaterialTheme.typography.bodyLarge)
                if (request.bytes > 0) Text(Formatter.formatFileSize(context, request.bytes))
            }
        }
    }, confirmButton = {
        Action(::confirm, prominent = true, enabled = valid) {
            Text(when (request.kind) {
                "open" -> "打开一次"
                "conflict", "duplicate", "running" -> "保存副本"
                else -> "下载"
            })
        }
    }, dismissButton = { Action(::cancel) { Text("取消") } })
}
