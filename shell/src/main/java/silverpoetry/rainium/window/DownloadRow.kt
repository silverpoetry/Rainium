package silverpoetry.rainium.window

import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import silverpoetry.rainium.design.LocalMiuix
import silverpoetry.rainium.design.NamedIconButton
import silverpoetry.rainium.design.BrowserProgress
import silverpoetry.rainium.design.BrowserListItem
import silverpoetry.rainium.design.BrowserCheckbox
import silverpoetry.rainium.design.BrowserDialog
import silverpoetry.rainium.design.CommandMenuButton
import silverpoetry.rainium.design.CommandItem
import silverpoetry.rainium.design.CommandDivider
import android.text.format.Formatter
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import silverpoetry.rainium.browser.DownloadReview
import silverpoetry.rainium.browser.TransferRate
import silverpoetry.rainium.design.ActionStyle
import silverpoetry.rainium.design.BrowserButton
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.downloads.*
import silverpoetry.rainium.platform.downloadLabel

@Composable
internal fun DownloadRow(item: Transfer, selecting: Boolean, selected: Boolean, regular: Boolean,
    toggle: () -> Unit, action: (FileAction) -> Unit) {
    val context = LocalContext.current
    val isNative = item.key is TransferKey.Browser
    val done = item.state == TransferState.COMPLETE
    val extension = regular && done && item.name.endsWith(".crx", true) &&
        context is silverpoetry.rainium.platform.ExtensionFileHost
    val previous = item.key is TransferKey.Previous
    val needsFile = previous && !item.connected
    val failed = item.state == TransferState.FAILED
    val shortName = remember(item.name) { fileLabel(item.name) }
    val kind = remember(shortName) { downloadFileKind(shortName) }
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val progress = remember(item.done, item.length, done, configuration) {
        fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes.coerceAtLeast(0))
        when {
            done -> size(item.length)
            item.length > 0 -> size(item.done) + " / " + size(item.length)
            else -> size(item.done)
        }
    }
    val status = when (item.state) {
        TransferState.COMPLETE -> when {
            needsFile -> "旧版下载 · 点按关联原文件"
            previous -> "旧版下载 · 已关联"
            else -> remember(item.modifiedMillis, configuration) {
                android.text.format.DateFormat.getDateFormat(context).format(java.util.Date(item.modifiedMillis))
            }
        }
        TransferState.FAILED -> item.issue?.downloadLabel ?: if (item.resumable) "已中断" else "下载失败"
        TransferState.PAUSED -> item.issue?.downloadLabel ?: if (isNative) "已暂停" else "等待系统恢复"
        TransferState.QUEUED -> "等待下载"
        TransferState.RUNNING -> item.percent?.let { "$it%" } ?: "正在下载"
    }
    var menu by remember(item.key, selecting) { mutableStateOf(false) }
    val isSelected = selected
    val colors = MaterialTheme.colorScheme
    val currentRate = if (item.state == TransferState.RUNNING && !item.finalizing) item.rate else null
    var stale by remember(currentRate, item.key) { mutableStateOf(false) }
    if (currentRate != null) LaunchedEffect(currentRate, item.key) {
        kotlinx.coroutines.delay((currentRate.sampledAt + TransferRate.STALL -
            android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0))
        stale = true
    }
    val speed = if (stale) 0L else currentRate?.at(android.os.SystemClock.elapsedRealtime())
    val rateLabel = speed?.let { Formatter.formatShortFileSize(context, it) + "/s" }
    val timeLabel = if (stale) null else currentRate?.remainingSeconds(
        item.done, item.length, android.os.SystemClock.elapsedRealtime())?.let(::remainingTime)
    BrowserListItem(card = true, containerColor = if (selected) colors.secondaryContainer else colors.surface,
        headlineContent = { Text(shortName, maxLines = 1, overflow = TextOverflow.MiddleEllipsis) },
        supportingContent = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (item.active) {
                    val percent = item.percent
                    if (percent == null && item.state == TransferState.RUNNING)
                        BrowserProgress(Modifier.fillMaxWidth().padding(top = 5.dp))
                    else if (percent != null)
                        BrowserProgress(progress = { percent / 100f },
                            modifier = Modifier.fillMaxWidth().padding(top = 5.dp))
                }
                val meta = if (done || item.state == TransferState.RUNNING && item.percent != null)
                    "$progress  ·  $status" else progress
                Text(meta, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                if (!done) {
                    val live = when {
                        item.state != TransferState.RUNNING -> status
                        item.finalizing -> "正在处理文件"
                        rateLabel == null -> "正在下载"
                        timeLabel == null -> rateLabel
                        else -> "$rateLabel  ·  $timeLabel"
                    }
                    Text(live, style = MaterialTheme.typography.bodySmall, color = when {
                        failed -> colors.error
                        item.state == TransferState.RUNNING -> colors.primary
                        else -> colors.onSurfaceVariant
                    })
                }
            }
        },
        leadingContent = {
            if (selecting) Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) { BrowserCheckbox(selected, null) }
            else Surface(shape = MaterialTheme.shapes.medium,
                color = if (LocalMiuix.current) colors.surfaceContainer else colors.secondaryContainer) {
                Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                    Icon(kind.icon, null, Modifier.size(22.dp))
                }
            }
        },
        trailingContent = if (selecting) null else ({
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isNative && item.state == TransferState.RUNNING && !item.finalizing)
                    NamedIconButton("暂停下载", { action(FileAction.PAUSE) }) { Icon(Icons.Outlined.Pause, null) }
                else if (isNative && item.resumable && item.state != TransferState.RUNNING)
                    NamedIconButton("继续下载", { action(FileAction.RESUME) }) { Icon(Icons.Outlined.PlayArrow, null) }
                else if (failed && item.key is TransferKey.SystemJob)
                    NamedIconButton("重新下载", { action(FileAction.RETRY) }) { Icon(Icons.Outlined.Refresh, null) }
                Box {
                    CommandMenuButton(menu, { menu = it }, "文件操作 " + shortName, icon = {
                        Icon(Icons.Outlined.MoreVert, null)
                    }) {
                        fun choose(choice: FileAction) {
                            menu = false
                            action(choice)
                        }
                        if (needsFile) {
                            CommandItem("关联原文件", Icons.Outlined.Link) { choose(FileAction.LINK) }
                        } else if (done) {
                            if (extension) CommandItem("安装扩展", Icons.Outlined.Extension) { choose(FileAction.INSTALL) }
                            else CommandItem("打开", Icons.AutoMirrored.Outlined.OpenInNew) { choose(FileAction.OPEN) }
                            CommandItem("用其他应用打开", Icons.Outlined.Apps) { choose(FileAction.OPEN_WITH) }
                            CommandItem("分享文件", Icons.Outlined.Share) { choose(FileAction.SHARE) }
                            CommandItem("另存为", Icons.Outlined.SaveAlt) { choose(FileAction.EXPORT) }
                            if (previous) CommandItem("取消关联", Icons.Outlined.LinkOff) { choose(FileAction.UNLINK) }
                        }
                        if (isNative && item.state == TransferState.RUNNING && !item.finalizing)
                            CommandItem("暂停下载", Icons.Outlined.Pause) { choose(FileAction.PAUSE) }
                        if (failed && item.key is TransferKey.SystemJob)
                            CommandItem("重新下载", Icons.Outlined.Refresh) { choose(FileAction.RETRY) }
                        if (isNative && item.resumable && item.state != TransferState.RUNNING)
                            CommandItem("继续下载", Icons.Outlined.PlayArrow) { choose(FileAction.RESUME) }
                        CommandItem("下载详情", Icons.Outlined.Info) { choose(FileAction.DETAILS) }
                        CommandDivider()
                        CommandItem("复制下载链接", Icons.Outlined.ContentCopy) { choose(FileAction.COPY_LINK) }
                        CommandItem("分享下载链接", Icons.Outlined.Link) { choose(FileAction.SHARE_LINK) }
                        if (regular) CommandItem("编辑下载地址", Icons.Outlined.Edit) { choose(FileAction.EDIT_LINK) }
                        if (done || failed || item.active) CommandDivider()
                        if (failed && isNative) {
                            CommandItem("删除未完成任务", Icons.Outlined.DeleteOutline, destructive = true) { choose(FileAction.HIDE) }
                        } else if (done || failed) {
                            CommandItem("从列表移除", Icons.Outlined.RemoveCircleOutline) { choose(FileAction.HIDE) }
                        }
                        if (done && !previous) CommandItem("删除文件", Icons.Outlined.DeleteOutline, destructive = true) {
                            choose(FileAction.DELETE)
                        }
                        if (item.active) CommandItem("取消下载", Icons.Outlined.Cancel, destructive = true) {
                            choose(FileAction.CANCEL)
                        }
                    }
                }
            }
        }),
        modifier = Modifier.semantics {
            if (selecting) this.selected = isSelected
        }.combinedClickable(
            onLongClickLabel = "选择下载记录",
            onLongClick = { menu = false; toggle() },
            onClickLabel = if (selecting) "选择" else if (needsFile) "关联原文件" else if (extension) "安装扩展" else if (done) "打开" else "文件操作",
            onClick = {
                if (selecting) toggle()
                else if (needsFile) action(FileAction.LINK)
                else if (extension) action(FileAction.INSTALL)
                else if (done) action(FileAction.OPEN)
                else menu = true
            },
        ),
    )
}

internal fun remainingTime(seconds: Long): String = when {
    seconds < 1 -> "即将完成"
    seconds < 60 -> "约" + seconds + "秒"
    seconds < 3600 -> "约" + (seconds + 59) / 60 + "分钟"
    seconds < 86400 -> "约" + seconds / 3600 + "小时" +
        ((seconds / 60) % 60).takeIf { it > 0 }?.let { it.toString() + "分" }.orEmpty()
    else -> "超过一天"
}

internal fun requiresExternalViewer(name: String): Boolean =
    fileLabel(name).substringAfterLast('.', "").lowercase() in
        setOf("apk", "apks", "xapk", "apkm", "aab", "dex", "exe", "sh", "bat", "jar", "msi", "crx")

@Composable
internal fun FileConfirmation(type: FileAction, name: String, dismiss: () -> Unit, confirm: () -> Unit) {
    val (title, detail, action) = when (type) {
        FileAction.HIDE -> Triple("删除未完成任务？", "当前下载进度也会丢失，无法再从此处继续。", "删除任务")
        FileAction.CANCEL -> Triple("取消下载？", "已下载的部分也会删除。", "取消下载")
        FileAction.DELETE -> Triple("删除文件？", "文件将从设备上删除。若要保留文件，请选择“从列表移除”。", "删除")
        else -> error("Unexpected confirmation")
    }
    BrowserDialog(dismiss, title = { Text(title) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(name, maxLines = 3, overflow = TextOverflow.MiddleEllipsis, style = MaterialTheme.typography.titleSmall)
            Text(detail)
        }
    }, confirmButton = {
        Action(confirm, destructive = true) { Text(action) }
    }, dismissButton = {
        Action(dismiss) { Text(if (type == FileAction.CANCEL) "继续下载" else "返回") }
    })
}

/** Never offer Open, batch actions or a progress bar for an unpublished file. */
@Composable
internal fun DownloadReviewRow(review: DownloadReview, enabled: Boolean, decide: (Boolean) -> Unit) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val source = review.origin.ifBlank { "来源不明" }
    val summary = if (review.size > 0) "$source  ·  " + Formatter.formatShortFileSize(context, review.size) else source
    BrowserListItem(card = true, containerColor = colors.surface,
        headlineContent = { Text(fileLabel(review.name), maxLines = 2, overflow = TextOverflow.MiddleEllipsis) },
        supportingContent = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(summary, style = MaterialTheme.typography.bodySmall)
                Text("此类文件可能有害，请仅在信任来源时保存。", color = colors.error,
                    style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BrowserButton({ decide(false) }, Modifier.weight(1f), enabled, ActionStyle.Tonal,
                        contentPadding = PaddingValues(horizontal = 8.dp)) { Text("取消") }
                    BrowserButton({ decide(true) }, Modifier.weight(1f), enabled, ActionStyle.Outlined,
                        contentPadding = PaddingValues(horizontal = 8.dp)) { Text("确认保存") }
                }
            }
        })
}
