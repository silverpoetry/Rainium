package silverpoetry.rainium.window

import silverpoetry.rainium.design.BrowserSheet
import silverpoetry.rainium.design.ActionStyle
import silverpoetry.rainium.design.BrowserButton
import silverpoetry.rainium.design.BrowserProgress
import silverpoetry.rainium.design.BrowserDialog
import silverpoetry.rainium.design.DialogGroup
import silverpoetry.rainium.design.DialogLink
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import android.content.ClipData
import android.content.ClipboardManager
import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Share
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import silverpoetry.rainium.address.WebAddress
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.downloads.*
import silverpoetry.rainium.platform.downloadLabel

private val WebAddress.preview get() = value.substringBefore('?').substringBefore('#').let { path ->
    if (path.length == value.length) path else path + "…"
}

@Composable
internal fun DownloadDetails(
    item: Transfer, requested: FileAction, mode: BrowsingMode, manager: AndroidDownloads, controller: WebTransfers?,
    previews: DownloadPreviews?, close: () -> Unit, report: (String) -> Unit, edit: (String) -> Unit, visit: (String) -> Unit,
) {
    val context = LocalContext.current
    var inspected by remember { mutableStateOf(false) }
    var links by remember { mutableStateOf<DownloadLinks?>(null) }
    var action by remember { mutableStateOf(requested) }
    val privateMode = mode == BrowsingMode.PRIVATE
    val key = item.key
    if (key is TransferKey.SystemJob) {
        LaunchedEffect(key) {
            links = withContext(Dispatchers.IO) {
                try { if (privateMode) null else manager.links(item) } catch (_: RuntimeException) { null }
            }
            inspected = true
        }
    } else DisposableEffect(key, controller, mode) {
        val ref = when (key) {
            is TransferKey.Previous -> TransferReference.Saved(key.id, item.length.coerceAtLeast(0))
            is TransferKey.Published -> TransferReference.Saved(key.id, item.length.coerceAtLeast(0))
            is TransferKey.Browser -> TransferReference.Live(key.guid)
            else -> null
        }
        val ticket = if (ref != null && controller != null) controller.resolve(mode, ref) {
            links = it
            inspected = true
        } else null
        if (ticket == null) inspected = true
        onDispose { ticket?.close() }
    }

    val link = links?.download
    val source = links?.page
    val copy = action == FileAction.COPY_LINK
    val sharing = action == FileAction.SHARE_LINK
    val sensitive = link != null && DownloadLinks.needsConfirmation(link, mode)

    fun send(address: WebAddress, share: Boolean) {
        if (share) {
            context.sendShare(address.value, item.name)?.let { report(it) }
            close()
            return
        }
        try {
            val clip = ClipData.newPlainText("下载链接", address.value)
            if (sensitive) clip.description.extras = android.os.PersistableBundle().apply {
                putBoolean("android.content.extra.IS_SENSITIVE", true)
            }
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
            if (android.os.Build.VERSION.SDK_INT < 33) report("下载链接已复制")
        } catch (_: RuntimeException) {
            report("无法写入剪贴板")
        }
        close()
    }

    // Details are useful immediately. Resolve the original link in its own row without
    // opening a temporary modal and replacing it when the data arrives.
    if (!inspected && action != FileAction.DETAILS) {
        var waiting by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { kotlinx.coroutines.delay(240); waiting = true }
        androidx.activity.compose.BackHandler(enabled = !waiting) { close() }
        if (waiting) BrowserDialog(close, title = { Text("正在读取下载信息") },
            text = { BrowserProgress(Modifier.fillMaxWidth()) },
            confirmButton = { Action(close, closeOnClick = true) { Text("取消") } })
        return
    }

    // Native lookups can answer synchronously inside DisposableEffect. Launch actions only
    // after composition observed the completed result, never with a link from an earlier frame.
    if (action != FileAction.DETAILS) LaunchedEffect(action, link) {
        if (link == null && action != FileAction.DETAILS) {
            action = FileAction.DETAILS
            return@LaunchedEffect
        }
        if (link == null) return@LaunchedEffect
        when {
            action == FileAction.EDIT_LINK && !privateMode -> { close(); edit(link.value) }
            (copy || sharing) && !sensitive -> send(link, sharing)
        }
    }
    if ((copy || sharing) && sensitive) {
        fun returnToSource() {
            if (requested == FileAction.DETAILS) action = FileAction.DETAILS else close()
        }
        BrowserDialog(::returnToSource,
            title = { Text(if (sharing) "分享完整链接？" else "复制完整链接？") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(link.authority, style = MaterialTheme.typography.titleSmall, maxLines = 2,
                        overflow = TextOverflow.MiddleEllipsis)
                    Text(when {
                        privateMode -> "链接将离开无痕窗口，可能包含访问凭证。"
                        link.loopback || link.localNetwork -> "这是本机或局域网链接，其他设备可能无法打开。"
                        else -> "链接带有参数，可能包含临时访问凭证。请勿转发给不信任的人。"
                    })
                }
            },
            confirmButton = {
                Action({ send(link, sharing) }, closeOnClick = true) { Text(if (sharing) "分享" else "复制") }
            },
            dismissButton = { Action(::returnToSource) { Text("取消") } })
        return
    }
    if (action != FileAction.DETAILS) return

    val status = when (item.state) {
        TransferState.COMPLETE -> when {
            key !is TransferKey.Previous -> "已保存"
            item.connected -> "旧版下载 · 已关联原文件"
            else -> "旧版下载 · 未关联"
        }
        TransferState.FAILED -> item.issue?.downloadLabel ?: "下载中断"
        TransferState.PAUSED -> item.issue?.downloadLabel ?: "已暂停"
        TransferState.RUNNING -> if (item.finalizing) item.savingLabel else "正在下载"
        TransferState.QUEUED -> "等待下载"
    }
    val amount = Formatter.formatFileSize(context, item.done.coerceAtLeast(0L)) +
        if (item.state != TransferState.COMPLETE && item.length > 0) " / " + Formatter.formatFileSize(context, item.length) else ""
    BrowserSheet("下载详情", close, inset = 0.dp) { finish ->
        Column(Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val kind = remember(item.name) { downloadFileKind(fileLabel(item.name)) }
            if (previews != null && item.state == TransferState.COMPLETE && kind.preview != null &&
                item.key !is TransferKey.Previous) {
                Box(Modifier.fillMaxWidth(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                    DownloadArtwork(item, kind, previews, size = 112.dp)
                }
            }
            DetailSection(fileLabel(item.name)) {
                Text("$status · $amount", color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (item.modifiedMillis > 0) Text(
                    (if (key is TransferKey.Browser) "开始于 " else "更新于 ") +
                        java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,
                            java.text.DateFormat.SHORT).format(java.util.Date(item.modifiedMillis)))
                item.directory?.let {
                    HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    Text("保存位置", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleSmall)
                    Text(it)
                }
            }
            DetailSection("下载链接") {
                if (!inspected) {
                    BrowserProgress(Modifier.fillMaxWidth())
                } else if (link == null) {
                    Text("此文件没有可用的原始链接。")
                } else {
                    Text(link.preview, maxLines = 3, overflow = TextOverflow.MiddleEllipsis,
                        style = MaterialTheme.typography.bodyMedium)
                    FlowRow(Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinkButton("复制", "复制链接", Icons.Outlined.ContentCopy) { finish { action = FileAction.COPY_LINK } }
                        LinkButton("分享", "分享链接", Icons.Outlined.Share) { finish { action = FileAction.SHARE_LINK } }
                        if (!privateMode) LinkButton("编辑", "编辑链接并新建下载", Icons.Outlined.Edit) {
                            finish { action = FileAction.EDIT_LINK }
                        }
                    }
                }
            }
            if (source != null) DetailSection("来源网页") {
                Text(source.authority, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
                DialogLink("打开来源网页", Icons.AutoMirrored.Outlined.OpenInNew) {
                    finish { close(); visit(source.value) }
                }
            }
        }
    }
}

@Composable
private fun DetailSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    DialogGroup {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface,
                maxLines = 4, overflow = TextOverflow.MiddleEllipsis)
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
                ProvideTextStyle(MaterialTheme.typography.bodyMedium) { content() }
            }
        }
    }
}

@Composable
private fun LinkButton(short: String, description: String, icon: ImageVector, activate: () -> Unit) {
    BrowserButton(style = ActionStyle.Tonal, onClick = activate,
        modifier = Modifier.semantics { contentDescription = description },
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
        Icon(icon, null, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(short)
    }
}
