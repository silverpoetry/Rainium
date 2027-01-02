package silverpoetry.rainium.window

import silverpoetry.rainium.design.PageFeedback
import silverpoetry.rainium.address.WebAddress
import silverpoetry.rainium.design.browserVerticalScroll
import silverpoetry.rainium.design.scrollSemantics
import androidx.compose.foundation.lazy.rememberLazyListState
import silverpoetry.rainium.design.ActionStyle
import silverpoetry.rainium.design.BrowserButton
import silverpoetry.rainium.design.BrowserProgress
import silverpoetry.rainium.platform.DownloadTarget
import silverpoetry.rainium.platform.DownloadHandoff
import silverpoetry.rainium.platform.DownloadHandoffs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import silverpoetry.rainium.design.DialogLink
import silverpoetry.rainium.design.LocalMiuix
import silverpoetry.rainium.design.PreferenceBarButton
import silverpoetry.rainium.design.preferenceBarControl
import silverpoetry.rainium.design.PreferenceScaffold
import silverpoetry.rainium.design.BrowserField
import silverpoetry.rainium.design.BrowserSearchField
import silverpoetry.rainium.design.preferenceGutter

import silverpoetry.rainium.design.BrowserDialog
import silverpoetry.rainium.design.DialogGroup
import silverpoetry.rainium.design.R as Glyphs
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.res.painterResource
import silverpoetry.rainium.design.CommandMenuButton
import silverpoetry.rainium.design.CommandItem
import silverpoetry.rainium.design.CommandDivider
import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import silverpoetry.rainium.browser.BrowserWindow
import silverpoetry.rainium.browser.DownloadSource
import silverpoetry.rainium.browser.TabInfo
import silverpoetry.rainium.browser.BrowsingMode
import silverpoetry.rainium.browser.DownloadCommand
import silverpoetry.rainium.browser.DownloadReview
import silverpoetry.rainium.browser.NavigationPolicy
import silverpoetry.rainium.browser.WebTransfers
import silverpoetry.rainium.downloads.*
import silverpoetry.rainium.documents.DocumentSource
import silverpoetry.rainium.platform.LocalNetworkHost
import silverpoetry.rainium.platform.ExtensionStore
import silverpoetry.rainium.platform.withPackages
import silverpoetry.rainium.browser.TransferReference

internal enum class FileAction { DETAILS, COPY_LINK, SHARE_LINK, EDIT_LINK, LINK, UNLINK, INSTALL, OPEN, OPEN_WITH, SHARE, EXPORT, HIDE, DELETE, CANCEL, PAUSE, RESUME, RETRY }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DownloadsPage(browser: BrowserWindow, owner: TabInfo?, mode: BrowsingMode, address: String?,
    proposed: String?, consumed: () -> Unit, dismiss: () -> Unit, rendering: RenderLifecycle) {
    val context = LocalContext.current
    val manager = remember(context) { AndroidDownloads(context) }
    val previews = remember(manager, mode) {
        if (mode == BrowsingMode.REGULAR) DownloadPreviews(context, manager) else null
    }
    val store = if (mode == BrowsingMode.REGULAR) context.applicationContext as? ExtensionStore else null
    val scope = rememberCoroutineScope()
    val directories = remember(context) { silverpoetry.rainium.platform.DownloadFolders(context) }
    var location by remember(context) { mutableStateOf(silverpoetry.rainium.platform.DownloadFolders.current(context)) }
    var preferred by remember(context) { mutableStateOf(DownloadTarget.preferred(context)) }
    var locationsVisible by remember { mutableStateOf(false) }
    var notificationsVisible by remember { mutableStateOf(false) }
    var defaultsVisible by remember { mutableStateOf(false) }
    var toolsVisible by remember { mutableStateOf(false) }
    var jobs by remember(manager, mode) { mutableStateOf<List<Transfer>?>(null) }
    var handoffs by remember(manager, mode) { mutableStateOf(emptyList<DownloadHandoff>()) }
    var unavailable by remember(manager, mode) { mutableStateOf(emptyList<String>()) }
    var finishing by remember(manager, mode) { mutableStateOf(emptyList<Transfer>()) }
    var native by remember(browser, mode) { mutableStateOf(emptyList<Transfer>()) }
    var reviews by remember(browser, mode) { mutableStateOf(emptyList<DownloadReview>()) }
    var controller by remember(browser) { mutableStateOf<WebTransfers?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    var writing by remember { mutableStateOf(false) }
    var url by remember(owner) { mutableStateOf<String?>(null) }
    LaunchedEffect(proposed, mode) {
        if (proposed != null) {
            if (mode == BrowsingMode.REGULAR) url = proposed
            consumed()
        }
    }
    var retry by remember(owner) { mutableStateOf<Transfer?>(null) }
    var manual by remember(browser, owner) { mutableStateOf<DownloadSource?>(null) }
    DisposableEffect(browser, owner) { onDispose { manual?.close() } }
    val feedback = remember { PageFeedback() }
    var options by remember(owner, mode) { mutableStateOf<Pair<Transfer, FileAction>?>(null) }
    var confirmation by remember { mutableStateOf<Pair<Transfer, FileAction>?>(null) }
    var exportItem by remember { mutableStateOf<Transfer?>(null) }
    var preview by remember(mode) { mutableStateOf<DocumentSource?>(null) }
    var chooseFile by remember(mode) { mutableStateOf(false) }
    var filter by remember { mutableStateOf<String?>(null) }
    var selected by remember(mode) { mutableStateOf(emptySet<TransferKey>()) }
    var reconnect by remember(owner, mode) { mutableStateOf<Transfer?>(null) }
    var pending by remember(mode) { mutableStateOf<TransferSelection?>(null) }
    var removing by remember { mutableStateOf(false) }
    val jobRates = remember(manager, mode) { silverpoetry.rainium.browser.TransferRates<TransferKey>() }

    val picker = if (chooseFile) rememberDocumentRoute() else null
    val previewMotion = rememberPageMotion(preview != null)
    val colors = MaterialTheme.colorScheme
    val paper = collectionPaper()
    val listRendering = rendering
        .behind(picker?.selection?.value != null, picker?.motion, paper)
        .behind(preview != null, previewMotion, paper)
    // Only the list's subscriptions and refresh loop are window-scoped.
    // Transfers, user actions and the retained list outlive these observers.
    val observingList = listRendering.active
    var observing by remember(manager, mode, observingList) { mutableStateOf(false) }
    DisposableEffect(browser, mode, observingList) {
        if (!observingList) return@DisposableEffect onDispose { }
        controller = browser.transfers()?.let { if (store == null) it else it.withPackages(context) }
        val subscription = controller?.watch(mode) { tasks ->
            val rows = tasks.map { it.row() }
            if (native.size > rows.size || native.indices.any { native[it].key != rows[it].key }) {
                val removed = native.filter { old -> rows.none { it.key == old.key } }
                if (removed.isNotEmpty()) {
                    if (mode == BrowsingMode.REGULAR) finishing = finishing + removed.filter { it.finalizing }
                    revision++
                }
            }
            native = rows
        }
        if (subscription == null && browser.policy.online) feedback.show("无法读取网页下载进度")
        val holds = controller?.watchReviews(mode) { reviews = it }
        onDispose {
            holds?.close()
            subscription?.close()
        }
    }

    LaunchedEffect(manager, mode, observingList) {
        if (!observingList) return@LaunchedEffect
        if (mode == BrowsingMode.PRIVATE) {
            jobs = emptyList()
            return@LaunchedEffect
        }
        try {
            callbackFlow {
                val subscription = manager.observePublished { trySend(Unit) }
                trySend(Unit)
                awaitClose { subscription.close() }
            }.flowOn(Dispatchers.IO).conflate().collect {
                if (observing) revision++ else observing = true
            }
        } catch (failure: CancellationException) {
            throw failure
        } catch (_: RuntimeException) {
            feedback.show("无法监测新文件，请手动刷新")
            observing = true
        }
    }

    // A provider callback during a read schedules one follow-up. Don't restart
    // a blocking cursor on every notification from MediaStore.
    LaunchedEffect(manager, mode, observing) {
        if (!observing || mode == BrowsingMode.PRIVATE) return@LaunchedEffect
        handoffs = withContext(Dispatchers.IO) { DownloadHandoffs.list(context) }
        var retries = 0
        while (isActive) {
            val generation = revision
            val last = jobs
            val snapshot = withContext(Dispatchers.IO) { manager.snapshot(last.orEmpty()) }
            // A successful action can invalidate the fallback rows while a
            // provider query is in flight. Never restore that old selection.
            if (jobs !== last) continue
            val system = snapshot.rows
            val now = android.os.SystemClock.elapsedRealtime()
            jobRates.retain(system.filter { it.state == TransferState.RUNNING }.mapTo(hashSetOf()) { it.key })
            jobs = system.map { job ->
                if (job.state == TransferState.RUNNING) job.copy(rate = jobRates.observe(job.key, job.done, now))
                else job
            }
            unavailable = snapshot.unavailable
            if (generation != revision) continue
            finishing = emptyList()
            if (unavailable.isEmpty()) retries = 0
            val wait = when {
                system.any { it.finalizing } -> 280L
                system.any { it.active } -> 950L
                unavailable.isNotEmpty() && retries++ < 2 -> 1500L
                else -> null
            }
            val events = snapshotFlow { revision }
            if (wait == null) events.first { it != generation }
            else withTimeoutOrNull(wait) { events.first { it != generation } }
        }
    }

    fun perform(failure: String, work: suspend () -> Unit) {
        scope.launch {
            try {
                feedback.clear()
                work()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: java.io.IOException) {
                feedback.show(failure)
            } catch (_: RuntimeException) {
                feedback.show(failure)
            }
        }
    }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val item = exportItem
        exportItem = null
        val destination: Uri? = result.data?.data
        if (item != null && result.resultCode == Activity.RESULT_OK && destination != null) {
            perform("无法保存副本，请检查可用空间和目录权限") {
                withContext(Dispatchers.IO) { manager.export(item, destination) }
                feedback.show("已保存副本")
            }
        }
    }

    fun action(item: Transfer, type: FileAction, confirmed: Boolean = false) {
        if (type == FileAction.LINK) {
            if (mode == BrowsingMode.REGULAR && item.key is TransferKey.Previous) reconnect = item
            return
        }
        if (type == FileAction.DETAILS || type == FileAction.COPY_LINK ||
            type == FileAction.SHARE_LINK || type == FileAction.EDIT_LINK) {
            options = item to type
            return
        }
        if (!confirmed && (type == FileAction.DELETE || type == FileAction.CANCEL ||
            type == FileAction.HIDE && item.key is TransferKey.Browser)) {
            confirmation = item to type
            return
        }
        val key = item.key
        if (key is TransferKey.Browser) {
            if (type == FileAction.RETRY) {
                var link: WebAddress? = null
                controller?.resolve(mode, TransferReference.Live(key.guid)) { link = it?.download }?.close()
                val target = link?.value
                if (target != null && mode == BrowsingMode.REGULAR) {
                    retry = item
                    url = target
                } else {
                    feedback.show("下载链接已失效，请回到原网页")
                }
                return
            }
            val command = when (type) {
                FileAction.PAUSE -> DownloadCommand.PAUSE
                FileAction.RESUME -> DownloadCommand.RESUME
                FileAction.CANCEL -> DownloadCommand.CANCEL
                FileAction.HIDE -> DownloadCommand.FORGET
                else -> return
            }
            if (controller?.control(mode, key.guid, command) != true) feedback.show("任务状态已改变，请刷新")
            return
        }
        val failure = when (type) {
            FileAction.INSTALL -> "文件已移走或无法打开扩展管理"
            FileAction.OPEN, FileAction.OPEN_WITH -> "文件已移走或没有可用的打开方式"
            FileAction.SHARE -> "无法分享这个文件"
            FileAction.RETRY -> "下载链接已失效，请回到原网页"
            FileAction.EXPORT -> "无法打开保存位置"
            FileAction.DELETE -> "文件已变化或无法删除，请刷新"
            else -> "无法更新下载任务"
        }
        perform(failure) {
            when (type) {
                FileAction.UNLINK -> {
                    withContext(Dispatchers.IO) { manager.unlink(item) }
                    revision++
                    feedback.show("已取消关联，原文件仍在下载目录")
                }
                FileAction.RETRY -> {
                    val source = withContext(Dispatchers.IO) { manager.retryAddress(item) }
                    retry = item
                    url = source
                }
                FileAction.INSTALL -> {
                    check(mode == BrowsingMode.REGULAR && item.name.endsWith(".crx", true))
                    val uri = withContext(Dispatchers.IO) { checkNotNull(manager.openIntent(key).data) }
                    val id = (key as? TransferKey.Published)?.let {
                        store?.packages?.expectedId(TransferReference.Saved(it.id, item.length.coerceAtLeast(0)))
                    }
                    installLocalExtension(context, uri, id)?.let { feedback.show(it) }
                }
                FileAction.OPEN, FileAction.OPEN_WITH -> {
                    val intent = withContext(Dispatchers.IO) { manager.openIntent(key) }
                    context.openDownloadedFile(item.name, intent, type == FileAction.OPEN_WITH,
                        privateMode = mode == BrowsingMode.PRIVATE) { preview = it }
                }
                FileAction.SHARE -> {
                    val intent = withContext(Dispatchers.IO) { manager.shareIntent(key) }
                    context.startActivity(Intent.createChooser(intent, "分享文件"))
                }
                FileAction.EXPORT -> {
                    val intent = withContext(Dispatchers.IO) { manager.exportIntent(item) }
                    exportItem = item
                    export.launch(intent)
                }
                FileAction.DELETE, FileAction.CANCEL, FileAction.HIDE -> {
                    withContext(Dispatchers.IO) {
                        when (type) {
                            FileAction.DELETE -> manager.delete(item)
                            FileAction.CANCEL -> manager.cancel(item)
                            else -> manager.hide(item)
                        }
                    }
                    jobs = jobs?.filterNot { it.key == key }
                    revision++
                    if (key is TransferKey.Published) store?.packages?.removed(key.id)
                }
                else -> Unit
            }
        }
    }

    val privateMode = mode == BrowsingMode.PRIVATE
    val canAdd = browser.policy.online && !privateMode
    // A native task can switch to review or finish while its details or cancel
    // confirmation is open. Do not retain actions on the old transfer.
    fun obsolete(key: TransferKey?) = key is TransferKey.Browser && native.none { it.key == key }
    if (observingList && obsolete(options?.first?.key)) SideEffect { options = null }
    if (observingList && obsolete(confirmation?.first?.key)) SideEffect { confirmation = null }

    val requested = filter?.trim().orEmpty()
    val awaiting = remember(reviews, requested) {
        reviews.filter { it.name.contains(requested, ignoreCase = true) }
    }
    val receipts = remember(handoffs, requested, privateMode) {
        if (privateMode) emptyList() else handoffs.filter {
            it.host.contains(requested, ignoreCase = true) || it.receiver.contains(requested, ignoreCase = true)
        }
    }
    val rows = remember(jobs, native, finishing, requested, privateMode) {
        val all = if (privateMode) native else mergeDownloads(native + finishing, jobs.orEmpty())
        if (requested.isBlank()) all else all.filter { it.name.contains(requested, ignoreCase = true) }
    }
    val chosen = remember(rows, selected) {
        if (selected.isEmpty()) emptyList() else rows.filter { it.key in selected }
    }
    val selecting = chosen.isNotEmpty()
    val empty = awaiting.isEmpty() && rows.isEmpty() && receipts.isEmpty() && jobs != null
    val addInBody = empty && canAdd && requested.isEmpty()
    LaunchedEffect(chosen.size, selected.size) {
        if (chosen.size < selected.size) selected = chosen.mapTo(linkedSetOf()) { it.key }
    }
    fun toggle(key: TransferKey) {
        if (!removing) selected = if (key in selected) selected - key else selected + key
    }
    fun back() {
        when {
            removing -> Unit
            selecting -> selected = emptySet()
            filter != null -> filter = null
            else -> dismiss()
        }
    }
    BackHandler { back() }
    pending?.let { batch ->
        RemoveDownloads(batch, cancel = { pending = null }) { delete ->
            pending = null
            removing = true
            perform("未能完成下载操作，请刷新后重试") {
                val failed = linkedSetOf<TransferKey>()
                try {
                    // Confirmed keys and operations are immutable. Never consume a newly completed row.
                    val external = batch.items.filterNot { it.key is TransferKey.Browser }
                    if (external.isNotEmpty()) failed += withContext(Dispatchers.IO) {
                        manager.removeSelected(external, delete)
                    }
                    val removed = external.mapTo(hashSetOf()) { it.key } - failed
                    if (removed.isNotEmpty()) jobs = jobs?.filterNot { it.key in removed }
                    for (record in external) {
                        val key = record.key as? TransferKey.Published ?: continue
                        if (key !in failed) store?.packages?.removed(key.id)
                    }
                    for (record in batch.items) {
                        val key = record.key as? TransferKey.Browser ?: continue
                        val command = if (record.active) DownloadCommand.CANCEL else DownloadCommand.FORGET
                        if (controller?.control(mode, key.guid, command) != true) failed += key
                    }
                    selected = failed
                    val count = batch.items.size - failed.size
                    feedback.show(when {
                        count == 0 -> "未能移除所选项目，请刷新后重试"
                        failed.isNotEmpty() -> "已处理 $count 项，其余 ${failed.size} 项未能移除"
                        delete -> "已删除 " + batch.complete + " 个文件"
                        else -> "已移除 " + count + " 项下载记录"
                    })
                } finally {
                    revision++
                    removing = false
                }
            }
        }
    }
    val miuix = LocalMiuix.current
    val title = if (selecting) "已选 " + chosen.size else "下载"
    val navigation: @Composable () -> Unit = {
        PreferenceBarButton(::back) {
            if (selecting) Icon(painterResource(R.drawable.ic_close), "退出选择")
            else Icon(painterResource(Glyphs.drawable.ic_back), "返回")
        }
    }
    val commands: @Composable RowScope.() -> Unit = {
        if (selecting) {
            val all = chosen.size == rows.size
            TextButton(onClick = {
                selected = if (all) emptySet() else rows.mapTo(linkedSetOf()) { it.key }
            }, enabled = !removing) { Text(if (all) "全不选" else "全选") }
            PreferenceBarButton({ pending = TransferSelection(chosen) }, enabled = !removing) {
                Icon(Icons.Outlined.DeleteOutline, "移除所选下载")
            }
        } else {
            PreferenceBarButton({ chooseFile = true }) { Icon(ImageVector.vectorResource(R.drawable.ic_folder), "打开本地文件") }
            if (!miuix) IconButton({ filter = if (filter == null) "" else null }) { Icon(painterResource(Glyphs.drawable.ic_search), "搜索下载") }
            if (canAdd && !addInBody) PreferenceBarButton({ url = "" }) { Icon(painterResource(Glyphs.drawable.ic_add), "新建下载") }
            if (!privateMode) Box(Modifier.preferenceBarControl()) {
                CommandMenuButton(toolsVisible, { toolsVisible = it }, "下载选项", icon = {
                    Icon(Icons.Outlined.MoreVert, null)
                }) {
                    CommandItem("默认下载器", Icons.Outlined.Link) {
                        toolsVisible = false
                        defaultsVisible = true
                    }
                    if (preferred !is DownloadTarget.App) CommandItem("默认下载位置", ImageVector.vectorResource(R.drawable.ic_folder)) {
                        toolsVisible = false
                        locationsVisible = true
                    }
                    CommandItem("下载通知", Icons.Outlined.Notifications) {
                        toolsVisible = false
                        notificationsVisible = true
                    }
                    CommandDivider()
                    CommandItem("刷新任务", Icons.Outlined.Refresh) { toolsVisible = false; revision++ }
                }
            }
        }
    }
    val transfers = rememberLazyListState()
    feedback.Host(Modifier.fillMaxSize()) { layer ->
        Surface(layer.fillMaxSize().renderContent(listRendering), color = paper) {
            PreferenceScaffold(
                title, expand = !selecting && (miuix || filter == null),
                isContentScrolled = { transfers.canScrollBackward },
                paper = paper, navigation = navigation,
                actions = { Row(verticalAlignment = Alignment.CenterVertically, content = commands) },
                materialBar = {
                    TopAppBar(title = { Text(title, maxLines = 1) }, windowInsets = WindowInsets(0),
                        navigationIcon = navigation, actions = commands)
                },
                pinnedContent = {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                        Column(Modifier.widthIn(max = 744.dp).fillMaxWidth()) {
                            if (miuix || filter != null) BrowserSearchField(filter.orEmpty(),
                                { filter = if (miuix && it.isEmpty()) null else it }, "按文件名搜索",
                                modifier = Modifier.padding(horizontal = preferenceGutter).padding(top = if (miuix) 12.dp else 6.dp,
                                    bottom = 6.dp),
                                enabled = !selecting, onClose = if (miuix) null else ({ filter = null }))

                            if (!privateMode && !selecting) {
                                DownloadNotificationStatus(open = notificationsVisible, showWarning = filter == null) {
                                    notificationsVisible = false
                                }
                            }
                            if (privateMode) Text("仅显示无痕下载任务。已保存的文件可在系统下载目录查看。", Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                            if (!privateMode && unavailable.isNotEmpty()) Row(
                                Modifier.fillMaxWidth().padding(horizontal = preferenceGutter),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(unavailable.joinToString("、") + "暂时无法刷新", Modifier.weight(1f),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                                TextButton({ revision++ }) { Text("重试") }
                            }
                            if (jobs == null || removing) BrowserProgress(Modifier.fillMaxWidth())
                        }
                    }
                },
            ) { inset ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    if (empty) Box(Modifier.fillMaxSize().padding(inset), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Outlined.FileDownload, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(if (requested.isNotEmpty()) "没有匹配的文件" else "暂无下载任务", Modifier.padding(16.dp),
                                style = MaterialTheme.typography.titleMedium)
                            if (addInBody) BrowserButton(style = ActionStyle.Tonal, onClick = { url = "" }) { Text("添加下载链接") }
                        }
                    }
                    val groups = remember(rows) { rows.groupBy { it.state == TransferState.COMPLETE } }
                    LazyColumn(
                        Modifier.widthIn(max = 744.dp).fillMaxSize().scrollSemantics(transfers), state = transfers,
                        contentPadding = PaddingValues(top = inset.calculateTopPadding(), bottom = inset.calculateBottomPadding() + 24.dp),
                    ) {
                        if (awaiting.isNotEmpty()) {
                            item("pending-files", contentType = "section") {
                                Text("待确认保存", Modifier.padding(start = if (miuix) 28.dp else 20.dp,
                                    top = 14.dp, bottom = 6.dp), style = MaterialTheme.typography.labelLarge,
                                    color = if (miuix) colors.onSurfaceVariant else colors.primary)
                            }
                            items(awaiting, key = { "review-${it.id}" }, contentType = { "review" }) { review ->
                                DownloadReviewRow(review, observingList && !selecting && !removing) { keep ->
                                    if (controller?.decide(mode, review, keep) == true) revision++
                                }
                            }
                        }
                        for (completed in listOf(false, true)) {
                            val group = groups[completed] ?: continue
                            item("section-$completed", contentType = "section") {
                                Text(if (completed) "已保存的文件" else "下载任务",
                                    Modifier.padding(start = if (miuix) 28.dp else 20.dp, top = 14.dp, bottom = 6.dp),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (miuix) colors.onSurfaceVariant else colors.primary)
                            }
                            items(group, key = { it.key.toString() }, contentType = { "transfer" }) { item ->
                                DownloadRow(item, selecting, item.key in selected, !privateMode, previews,
                                    toggle = { toggle(item.key) }, action = { action(item, it) })
                            }
                        }
                        if (!selecting && receipts.isNotEmpty()) {
                            item("receipts") {
                                Text("已交给其他应用", Modifier.padding(start = if (miuix) 28.dp else 20.dp,
                                    top = 14.dp, bottom = 6.dp), style = MaterialTheme.typography.labelLarge,
                                    color = colors.onSurfaceVariant)
                            }
                            items(receipts, key = { "sent-" + it.time }, contentType = { "sent" }) { sent ->
                                val whenSent = remember(sent.time) {
                                    java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,
                                        java.text.DateFormat.SHORT).format(java.util.Date(sent.time))
                                }
                                ListItem(headlineContent = { Text(sent.host.ifEmpty { "下载链接" }, maxLines = 1) },
                                    supportingContent = { Text("$whenSent · 到 " + sent.receiver + " 查看结果") },
                                    trailingContent = {
                                        IconButton({
                                            DownloadHandoffs.forget(context, sent.time)
                                            handoffs = handoffs - sent
                                        }) { Icon(Icons.Outlined.DeleteOutline, "移除转交记录") }
                                    },
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                        .clip(RoundedCornerShape(16.dp)))
                            }
                        }
                    }
                }
            }
        }
    }

    if (locationsVisible && !privateMode)
        DownloadLocations(directories, location, onChange = { location = it }, close = { locationsVisible = false })
    if (picker != null) OpenLocalDocument(privateMode, { chooseFile = false }, picker)
    if (!privateMode) reconnect?.let { item ->
        key(owner, item.key) {
            ReconnectDownload(item, manager, close = { reconnect = null }) {
                reconnect = null
                revision++
                val open = if (item.name.endsWith(".crx", true)) FileAction.INSTALL else FileAction.OPEN
                action(item.copy(connected = true), open)
            }
        }
    }
    if (previewMotion != null) PageSlide(previewMotion, preview != null) {
        val file = remember { preview } ?: return@PageSlide
        DocumentViewer(file, privateMode) { preview = null }
    }

    options?.let { (snapshot, action) ->
        key(snapshot.key) {
            val current = rows.firstOrNull { it.key == snapshot.key } ?: snapshot
            DownloadDetails(current, action, mode, manager, controller, previews, close = { options = null },
                report = { feedback.show(it) }, edit = { retry = null; url = it },
                visit = { link ->
                    fun open(allowed: Boolean) {
                        if (!scope.isActive || !allowed) return
                        if (browser.navigate(link)) dismiss() else feedback.show("无法打开来源网页")
                    }
                    val access = context as? LocalNetworkHost
                    val origin = NavigationPolicy.WEB.resolve(link)
                    if (origin != null && origin.localNetwork && access != null)
                        access.requestLocalAccess(origin.authority, ::open)
                    else open(origin != null)
                })
        }
    }

    confirmation?.let { (item, type) ->
        FileConfirmation(type, fileLabel(item.name), { confirmation = null }) {
            confirmation = null
            action(item, type, true)
        }
    }
    if (defaultsVisible && !privateMode) {
        DownloaderPicker(preferred, true, { defaultsVisible = false }) {
            it.save(context)
            preferred = it
            defaultsVisible = false
        }
    }
    url?.let { input ->
        var target by remember(owner) { mutableStateOf(preferred) }
        var taskFolder by remember(owner) { mutableStateOf(location) }
        var folderError by remember(owner) { mutableStateOf<String?>(null) }
        val pickFolder = rememberDownloadFolderPicker(taskFolder, { folderError = it }) {
            taskFolder = it
            folderError = null
        }
        var picker by remember { mutableStateOf(false) }
        var problem by remember { mutableStateOf<String?>(null) }
        val useBrowser = target == DownloadTarget.Rainium
        val external = target as? DownloadTarget.App
        val label = downloaderLabel(target)
        val reselect = label.missing || problem != null
        val browserAvailable = owner?.mode == BrowsingMode.REGULAR && controller != null
        val endpoint = remember(input) { NavigationPolicy.WEB.resolve(input.trim()) }
        fun clearEntry() { url = null; retry = null }
        // A folder picker temporarily owns the surface. The draft stays with this page.
        if (picker) DownloaderPicker(target, false, { picker = false }) {
            target = it
            folderError = null
            problem = null
            picker = false
        } else if (!locationsVisible) BrowserDialog({ if (!writing) clearEntry() },
            title = { Text(if (retry == null) "新建下载" else "重新下载") },
            bodyScrolls = true, text = {
                DownloadEditor(input, endpoint, address, location.label, taskFolder.label, !writing, browserAvailable,
                    target, label, problem ?: folderError, change = { url = it.take(8192); problem = null },
                    chooseFolder = pickFolder, restoreFolder = { taskFolder = location; folderError = null },
                    chooseTarget = { picker = true })
            }, confirmButton = {
                Action({
                    if (writing || label.loading) return@Action
                    if (reselect) {
                        picker = true
                        return@Action
                    }
                    val destination = endpoint ?: return@Action
                    writing = true
                    fun enqueue(allowed: Boolean) {
                        if (!scope.isActive) return
                        if (!allowed) {
                            writing = false
                            return
                        }
                        if (external != null) {
                            try {
                                if (!privateMode && external.send(context, destination)) {
                                    clearEntry()
                                    handoffs = DownloadHandoffs.list(context)
                                }
                                else problem = "无法交给此应用，请选择其他下载器"
                            } finally { writing = false }
                            return
                        }
                        val native = useBrowser
                        perform(if (native) "无法新建浏览器下载，请重新打开下载页" else "无法新建下载，请检查系统下载服务") {
                            try {
                                val old = retry
                                if (native) {
                                    val source = manual ?: browser.manualDownloads(checkNotNull(owner))?.also { manual = it }
                                    check(source?.enqueue(destination.value) == true)
                                    val oldBrowser = old?.key as? TransferKey.Browser
                                    if (oldBrowser != null) controller?.control(mode, oldBrowser.guid, DownloadCommand.FORGET)
                                } else {
                                    withContext(Dispatchers.IO) { manager.add(destination.value, taskFolder) }
                                    if (old != null) {
                                        val oldBrowser = old.key as? TransferKey.Browser
                                        if (oldBrowser != null) {
                                            controller?.control(mode, oldBrowser.guid, DownloadCommand.FORGET)
                                        } else {
                                            try { withContext(Dispatchers.IO) { manager.hide(old) } }
                                            catch (cancelled: CancellationException) { throw cancelled }
                                            catch (_: IllegalStateException) { feedback.show("新任务已添加，旧记录未移除") }
                                        }
                                    }
                                }
                                clearEntry()
                                revision++
                            } finally { writing = false }
                        }
                    }
                    val access = context as? LocalNetworkHost
                    if (destination.localNetwork && access != null) access.requestLocalAccess(destination.authority, ::enqueue)
                    else enqueue(true)
                }, enabled = !writing && !label.loading && (reselect || endpoint != null &&
                    (!useBrowser || browserAvailable)), prominent = true) {
                    Text(when {
                        reselect -> "重新选择"
                        external != null -> "交给应用"
                        else -> "下载"
                    })
                }
            }, dismissButton = { Action({ clearEntry() }, enabled = !writing) { Text("取消") } })
    }
}


@Composable
internal fun DownloadEditor(
    input: String, endpoint: WebAddress?, address: String?, defaultFolder: String, taskFolder: String,
    enabled: Boolean, browserAvailable: Boolean,
    target: DownloadTarget, label: DownloaderLabel, problem: String?, change: (String) -> Unit,
    chooseFolder: () -> Unit, restoreFolder: () -> Unit, chooseTarget: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Column(Modifier.fillMaxWidth().browserVerticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column {
            BrowserField(input, change, Modifier.fillMaxWidth(), enabled = enabled, label = "文件链接",
                maxLines = 3, isError = input.isNotBlank() && endpoint == null,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri, autoCorrectEnabled = false))
            if (address != null && address != input) {
                DialogLink("填入当前网址", Icons.Outlined.Link, enabled) { change(address) }
            }
            if (endpoint?.secure == false) Text("此链接使用未加密的 HTTP 连接", Modifier.padding(6.dp),
                color = colors.onSurfaceVariant, style = type.bodyMedium)
        }
        DialogGroup {
            DialogLink("下载器（仅本次）", Icons.Outlined.Link, enabled, summary = label.text, onClick = chooseTarget)
            if (target == DownloadTarget.System) {
                DialogLink("保存位置（仅本次）", ImageVector.vectorResource(R.drawable.ic_folder),
                    enabled, summary = taskFolder, onClick = chooseFolder)
                if (taskFolder != defaultFolder) {
                    TextButton(onClick = restoreFolder, enabled = enabled, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Text("使用默认位置", color = colors.onSurface)
                    }
                }
            }
        }
        val detail = when (target) {
            DownloadTarget.Rainium -> if (browserAvailable) "沿用网页登录状态，默认保存到 $defaultFolder"
                else "浏览器下载暂时不可用"
            DownloadTarget.System -> "交给系统下载，不带登录信息"
            is DownloadTarget.App -> if (label.missing) "原来的下载器已移除或停用，请选择其他下载器。"
                else target.component.packageName + "\n只发送完整链接，链接可能含临时凭证。不会发送 Cookie、请求头和来源页。"
        }
        Text(detail, Modifier.padding(horizontal = 8.dp), color = colors.onSurfaceVariant, style = type.bodyMedium)
        if (problem != null) Text(problem, color = colors.error, style = type.bodyMedium)
    }
}
