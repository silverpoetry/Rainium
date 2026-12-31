package silverpoetry.rainium.window

import silverpoetry.rainium.design.BrowserDialog
import androidx.compose.ui.text.style.TextOverflow
import silverpoetry.rainium.design.FileMessage
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import silverpoetry.rainium.browser.BrowserPrompt
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import silverpoetry.rainium.design.MiuixActionMessage
import silverpoetry.rainium.design.LocalMiuix
import silverpoetry.rainium.downloads.AndroidDownloads
import silverpoetry.rainium.downloads.fileLabel

private const val NOTICE_MILLIS = 6500L

@Composable
internal fun DownloadReady(actions: BrowserActions, modifier: Modifier) {
    val id = actions.downloaded ?: return
    key(id) { PublishedDownload(id, actions, modifier) }
}

@Composable
private fun PublishedDownload(id: Long, actions: BrowserActions, modifier: Modifier) {
    val context = LocalContext.current
    val manager = remember(context) { AndroidDownloads(context) }
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf<String?>(null) }
    var missing by remember { mutableStateOf(false) }
    var opening by remember { mutableStateOf(false) }
    LaunchedEffect(id) {
        try {
            name = withContext(Dispatchers.IO) { manager.publishedFile(id).first }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: RuntimeException) { missing = true }
    }
    fun open(choose: Boolean = false) {
        if (opening || !actions.canOpenDownload(id)) return
        if (missing) return actions.showDownloads()
        opening = true
        scope.launch {
            try {
                actions.openPublishedFile(context, id, choose, name) { actions.canOpenDownload(id) }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: RuntimeException) { missing = true }
            finally { opening = false }
        }
    }
    val extension = name?.endsWith(".crx", true) == true && actions.regularPage
    val action = if (missing) "查看下载" else if (extension) "安装" else "打开"
    if (LocalMiuix.current) {
        // Wait for the checked display name. Never flash an empty, disabled action.
        if (missing || name != null) {
            DownloadResult(name?.let(::fileLabel), missing, modifier, { open() }, {
                if (id == actions.downloaded) actions.dismissDownload()
            }, choose = if (extension) null else ({ open(true) }), install = extension)
        }
        return
    }
    val timeout = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
        NOTICE_MILLIS, containsText = true, containsControls = true) ?: NOTICE_MILLIS
    LaunchedEffect(timeout, opening) {
        if (!opening) {
            delay(timeout)
            if (id == actions.downloaded) actions.dismissDownload()
        }
    }
    if (missing || name != null) {
        val message = if (missing) "无法直接打开" else "下载完成"
        FileMessage(name ?: message, if (name != null) message else null, action,
            { open() }, modifier.padding(12.dp), trailing = if (missing || extension) null else { { ChooseReader { open(true) } } })
    }
}

@Composable
private fun ChooseReader(choose: () -> Unit) {
    IconButton(onClick = choose, modifier = Modifier.size(48.dp)) {
        Icon(Icons.AutoMirrored.Outlined.OpenInNew, "用其他应用打开", Modifier.size(18.dp))
    }
}

@Composable
fun DownloadResult(name: String?, missing: Boolean, modifier: Modifier, open: () -> Unit, dismiss: () -> Unit,
    choose: (() -> Unit)? = null, install: Boolean = false) {
    MiuixActionMessage(if (missing) "无法直接打开" else "下载完成", name,
        if (missing) "查看下载" else if (install) "安装" else "打开", NOTICE_MILLIS, modifier, onAction = open, onDismiss = dismiss,
        leading = { NoticeIcon(if (missing) Icons.Outlined.ErrorOutline else Icons.Outlined.CheckCircle) },
        trailing = if (missing || choose == null) null else { { ChooseReader(choose) } })
}

@Composable
private fun NoticeIcon(icon: ImageVector) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
}

/** Only offers that still require a decision reach this dialog. The caller
 * owns the request until the exit transition has finished. */
@Composable
internal fun DownloadOffer(request: BrowserPrompt, bytes: Long, dismiss: () -> Unit) {
    val context = LocalContext.current
    val filename = remember(request) { fileLabel(request.paragraphs.firstOrNull().orEmpty()) }
    val kind = remember(filename) { downloadFileKind(filename) }
    val summary = if (bytes > 0) kind.label + " · " + Formatter.formatShortFileSize(context, bytes) else kind.label
    fun answer(accepted: Boolean) {
        dismiss()
        request.answer(accepted, false)
    }
    BrowserDialog(
        onDismissRequest = { answer(false) },
        title = { Text(request.title.ifBlank { "下载文件" }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Icon(kind.icon, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onSurface)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(filename, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
                            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text(summary, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                request.paragraphs.drop(1).forEach { Text(it) }
            }
        },
        dismissButton = { Action(onClick = { answer(false) }) { Text(request.negative.ifBlank { "取消" }) } },
        confirmButton = {
            Action(onClick = { answer(true) }, prominent = true, closeOnClick = true) { Text(request.positive) }
        },
    )
}
