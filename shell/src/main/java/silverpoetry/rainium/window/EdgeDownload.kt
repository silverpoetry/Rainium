package silverpoetry.rainium.window

import silverpoetry.rainium.design.FeedbackSurface
import silverpoetry.rainium.design.ActionStyle
import silverpoetry.rainium.design.BrowserButton
import silverpoetry.rainium.design.LocalMiuix
import silverpoetry.rainium.design.MessageLabel
import silverpoetry.rainium.design.BrowserMessage
import silverpoetry.rainium.design.MessageAction

import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.platform.*

internal fun WindowState.extensionOfferPage(): Boolean =
    extensionManager || (connection == Connection.ENCRYPTED &&
        address.startsWith("https://microsoftedge.microsoft.com/", true))

/** Rendered above a committed secure detail page. Neither navigation nor observation downloads anything. */
@Composable
internal fun EdgeDownload(state: WindowState, modifier: Modifier) {
    val context = LocalContext.current
    val host = context as? ExtensionFileHost ?: return
    if (state.extensionManager) {
        val file = host.stagedExtension ?: return
        BrowserMessage(modifier, leading = { Icon(Icons.Outlined.Extension, null, Modifier.size(28.dp)) },
            action = { MessageAction("取消", host::discardExtension) }) {
            MessageLabel(file.name, "点「从文件安装」查看权限")
        }
        return
    }
    if (Build.VERSION.SDK_INT < 29 || state.connection != Connection.ENCRYPTED) return
    val product = remember(state.address) { EdgeProduct.fromPage(state.address) } ?: return
    val store = context.applicationContext as? ExtensionStore ?: return
    key(state.selected, product.id) {
        EdgeProductAction(product, store.packages, host, modifier)
    }
}

@Composable
private fun EdgeProductAction(product: EdgeProduct, packages: ExtensionTransfers, host: ExtensionFileHost,
    modifier: Modifier) {
    var status by remember { mutableStateOf<PackageStatus?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var preparing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    DisposableEffect(packages, product.id) {
        val observer = packages.observe(product) { status = it }
        onDispose { observer.close() }
    }
    val task = status?.transfer
    val file = status?.file
    val loading = task?.phase == DownloadPhase.RUNNING
    val verifying = loading && task.total > 0 && task.received == task.total
    val caption = when {
        file != null -> "安装扩展"
        task == null -> "下载扩展"
        task.phase == DownloadPhase.PAUSED -> "继续下载"
        task.phase == DownloadPhase.INTERRUPTED -> "重试下载"
        verifying -> "正在验签"
        task.total > 0 -> "下载中 " + (100L * task.received / task.total).coerceIn(0, 100) + "%"
        else -> "正在下载"
    }

    val error = message ?: if (task?.phase == DownloadPhase.INTERRUPTED) {
        if (task.issue == DownloadIssue.CONTENT) "文件或签名校验未通过"
        else task.issue?.downloadLabel
    } else null
    val frame = modifier.widthIn(max = 320.dp)
    if (loading) {
        FeedbackSurface(frame) {
            Row(Modifier.padding(start = 16.dp, end = 4.dp).heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (task.total > 0 && !verifying)
                    CircularProgressIndicator({ task.received.toFloat() / task.total }, Modifier.size(20.dp),
                        strokeWidth = 2.dp)
                else CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(caption, Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.labelLarge)
                if (!verifying) IconButton(onClick = {
                    packages.control(task.mode, task.id, DownloadCommand.PAUSE)
                }) { Icon(Icons.Outlined.Pause, "暂停下载扩展") }
            }
        }
        return
    }
    fun perform() {
        if (preparing) return
        message = null
        when {
            file != null -> {
                preparing = true
                scope.launch {
                    val accessible = withContext(Dispatchers.IO) {
                        try { context.contentResolver.openFileDescriptor(file.uri, "r")?.use { true } == true }
                        catch (_: Exception) { false }
                    }
                    if (!accessible) {
                        file.uri.lastPathSegment?.toLongOrNull()?.let(packages::removed)
                        message = "文件已移走，可重新下载"
                    } else if (!host.prepareExtension(file)) message = "暂时无法打开扩展管理"
                    preparing = false
                }
            }
            task != null -> packages.control(task.mode, task.id, DownloadCommand.RESUME)
            else -> packages.start(product)
        }
    }
    if (error != null) {
        BrowserMessage(frame, action = { MessageAction(caption, ::perform, enabled = !preparing) }) {
            Text(error)
        }
    } else {
        BrowserButton(::perform, frame.heightIn(min = 48.dp), enabled = !preparing,
            style = if (LocalMiuix.current) ActionStyle.Tonal else ActionStyle.Primary) {
            Icon(when {
                file != null -> Icons.Outlined.Extension
                task?.phase == DownloadPhase.PAUSED -> Icons.Outlined.PlayArrow
                task != null -> Icons.Outlined.Refresh
                else -> Icons.Outlined.FileDownload
            }, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(caption)
        }
    }
}
