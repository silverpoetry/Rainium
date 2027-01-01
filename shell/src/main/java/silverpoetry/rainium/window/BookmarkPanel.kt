package silverpoetry.rainium.window

import silverpoetry.rainium.design.BrowserLazySheet

import silverpoetry.rainium.design.readOnlyLabel
import silverpoetry.rainium.design.browserVerticalScroll
import silverpoetry.rainium.design.scrollSemantics
import silverpoetry.rainium.design.NamedIconButton
import silverpoetry.rainium.design.CategoryFolderButton
import silverpoetry.rainium.design.DialogChoice
import silverpoetry.rainium.design.preferenceGutter
import silverpoetry.rainium.design.LocalMiuix
import silverpoetry.rainium.design.CategoryChip
import silverpoetry.rainium.design.BrowserField
import silverpoetry.rainium.design.BrowserDialog
import silverpoetry.rainium.design.CommandMenuButton
import silverpoetry.rainium.design.CommandItem
import silverpoetry.rainium.design.CommandDivider
import silverpoetry.rainium.design.CommandChoiceGroup
import androidx.compose.material.icons.Icons as MenuIcons
import androidx.compose.material.icons.outlined.*
import android.database.SQLException
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.design.R as Icons

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BookmarkPanel(actions: BrowserActions, ui: LibraryInteraction, store: Bookmarks, page: Bookmark?, open: (Bookmark) -> Boolean, dismiss: () -> Unit, homePins: HomePins?, openTabs: (List<Bookmark>) -> Boolean) {
    val readOnly = !actions.regularPage
    val pane = actions.library.books
    val query = pane.query
    var revision by remember { mutableIntStateOf(0) }
    val treeRevision = actions.treeRevision
    var selected by remember { mutableStateOf<SavedBookmark?>(null) }
    var adding by remember { mutableStateOf<Bookmark?>(null) }
    var openFailed by remember { mutableStateOf(false) }
    fun reload() {
        selected = null
        adding = null
        revision++
    }
    val order = pane.order
    val folder = pane.folder
    val loaded = remember(store, pane, folder, query, revision, treeRevision) { mutableStateOf<BookmarkPage?>(null) }
    var folders by remember { mutableStateOf(emptyList<String>()) }
    var menu by remember { mutableStateOf(false) }
    var mode by ui.selecting
    var picked by remember { mutableStateOf(emptyMap<Long, SavedBookmark>()) }
    var removed by remember { mutableStateOf(emptyList<SavedBookmark>()) }
    var busy by remember { mutableStateOf(false) }
    val feedback = ui.feedback
    var dialog by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun finish() { mode = false; picked = emptyMap(); dialog = null }
    fun toggle(row: SavedBookmark) {
        picked = if (row.id in picked) picked - row.id else picked + (row.id to row)
    }
    fun apply(destination: String?, undo: Boolean = false) {
        if (busy || !actions.regularPage) return
        val rows = if (undo) removed else picked.values.toList()
        busy = true
        dialog = null
        scope.launch {
            try {
                val ok = if (undo) store.restore(rows) else store.change(rows, destination)
                val result = when {
                    !ok -> "书签已更新，本次操作未生效"
                    undo -> "已恢复 ${rows.size} 条书签"
                    destination == null -> "已删除 ${rows.size} 条书签"
                    else -> "已移动 ${rows.size} 条书签"
                }
                if (ok && !undo && destination == null) {
                    removed = rows
                    feedback.show(result, "撤销删除") { apply(null, true) }
                } else {
                    if (ok && undo) removed = emptyList()
                    feedback.show(result)
                }
                finish()
                reload()
            } catch (_: SQLException) { feedback.show("操作失败，请重试") }
            finally { busy = false }
        }
    }
    LaunchedEffect(revision, treeRevision) {
        try {
            folders = store.folders()
            if (pane.folder !in folders) pane.filter(null)
        } catch (_: SQLException) { feedback.show("无法读取文件夹") }
    }
    val files = if (readOnly) null else rememberBookmarkFiles(store) { notice ->
        feedback.show(notice)
        reload()
    }
    CollectionPage(false, actions, ui, if (mode) ::finish else dismiss,
        if (mode) "已选择${picked.size}项" else null,
        filters = if (folders.isEmpty()) null else ({ BookmarkCategories(pane, folders) }),
        header = { compact ->
            if (mode) {
                val rows = loaded.value?.items.orEmpty()
                val all = rows.isNotEmpty() && rows.all { it.id in picked }
                LibrarySelectAll(!busy && rows.isNotEmpty(), all) {
                    val batch = rows.associateBy { it.id }
                    picked = if (all) picked - batch.keys else picked + batch
                }
            } else {
                val quickSelect = LocalMiuix.current
                val canSelect = !busy && !loaded.value?.items.isNullOrEmpty()
                if (quickSelect) NamedIconButton("进入书签多选", { mode = true },
                    Modifier.libraryControl(compact), enabled = canSelect) {
                    Icon(MenuIcons.Outlined.CheckBox, null)
                }
                Box(Modifier.libraryControl(compact)) {
                    CommandMenuButton(menu, { menu = it }, "书签选项", icon = {
                        if (LocalMiuix.current) Icon(MenuIcons.Outlined.MoreVert, null)
                        else Icon(painterResource(Icons.drawable.ic_more), null)
                    }) {
                        if (!quickSelect) CommandItem("选择书签", MenuIcons.Outlined.Checklist, enabled = canSelect) {
                            menu = false; mode = true
                        }
                        if (removed.isNotEmpty()) CommandItem("撤销删除", MenuIcons.Outlined.Restore) {
                            menu = false
                            apply(null, true)
                        }
                        if (page != null) CommandItem("收藏此页", MenuIcons.Outlined.BookmarkAdd) {
                            menu = false; adding = page
                        }
                        if (!quickSelect || removed.isNotEmpty() || page != null) CommandDivider()
                        CommandChoiceGroup("排序方式", MenuIcons.Outlined.Sort,
                            listOf("从新到旧", "从旧到新", "按标题排序", "按网址排序"), order.ordinal) { index ->
                            pane.sort(BookmarkOrder.entries[index])
                            menu = false
                        }
                        if (files != null) {
                            CommandDivider()
                            CommandItem("导入书签", MenuIcons.Outlined.FileDownload) { menu = false; files.read() }
                            CommandItem("导出全部书签", MenuIcons.Outlined.FileUpload) { menu = false; files.write() }
                        }
                    }
                }
            }
        }, selectionActions = {
            val enabled = !busy && picked.isNotEmpty()
            TextButton(enabled = enabled, onClick = { dialog = "打开" }) { Text("打开") }
            if (!readOnly) TextButton(enabled = enabled, onClick = { dialog = "移动" }) { Text("移动") }
            if (!readOnly) TextButton(enabled = enabled, onClick = { dialog = "删除" },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("删除") }
        }) { dockSpace ->
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = preferenceGutter)) {
            if (openFailed) Text("部分网址无法打开", color = MaterialTheme.colorScheme.error)
            key(pane, query, revision, folder, treeRevision) {
                val underCategories = folders.isNotEmpty() && !openFailed
                BookmarkRows(store, pane, loaded, dockSpace, underCategories, if (mode) picked.keys else null,
                    { row -> mode = true; toggle(row) }, homePins,
                    { if (open(it)) dismiss() else openFailed = true }, if (readOnly) null else ({ selected = it }))
            }
        }
    }
    dialog?.let { action ->
        var target by remember { mutableStateOf("") }
        BrowserDialog(onDismissRequest = { dialog = null }, title = { Text("${action} ${picked.size} 条书签") },
            text = {
                when (action) {
                    "移动" -> Column {
                        BrowserField(target, { target = it.take(Bookmark.MAX_FOLDER).filterNot(Char::isISOControl) }, Modifier.fillMaxWidth(),
                            label = "文件夹名称，留空移至未分类", singleLine = true)
                        val choices = rememberLazyListState()
                        LazyRow(Modifier.padding(top = 12.dp).scrollSemantics(choices), state = choices,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(folders, key = { it }) { name ->
                                CategoryChip(name.ifEmpty { "未分类" }, target == name) { target = name }
                            }
                        }
                    }
                    "打开" -> Text(if (readOnly) "在新的无痕标签页中打开这些网站。" else "在新的普通标签页中打开这些网站。")
                    else -> Text("关闭书签面板前可以撤销这次删除。")
                }
            },
            confirmButton = { Action(onClick = {
                when (action) {
                    "移动" -> apply(target.trim())
                    "打开" -> {
                        dialog = null
                        if (openTabs(picked.values.map { it.value })) dismiss() else openFailed = true
                    }
                    else -> apply(null)
                }
            }, destructive = action == "删除") { Text(action) } },
            dismissButton = { Action(onClick = { dialog = null }) { Text("取消") } })
    }
    selected?.let { BookmarkEditor(store, it, it.value, ::reload) { selected = null } }
    adding?.let { SavePage(store, it, ::reload) }
}

@Composable
private fun BookmarkCategories(pane: BookPane, folders: List<String>) {
    val miuix = LocalMiuix.current
    val current = pane.folder
    var choosing by remember { mutableStateOf(false) }
    LazyRow(state = pane.folderPosition, modifier = Modifier.fillMaxWidth().zIndex(1f)
        .scrollSemantics(pane.folderPosition).selectableGroup(),
        contentPadding = PaddingValues(horizontal = preferenceGutter, vertical = if (miuix) 6.dp else 0.dp),
        horizontalArrangement = Arrangement.spacedBy(if (miuix) 12.dp else 8.dp)) {
        if (miuix) item(contentType = "folderPicker") { CategoryFolderButton { choosing = true } }
        item { CategoryChip("全部", current == null) { pane.filter(null) } }
        items(folders, key = { it }) { name ->
            CategoryChip(name.ifEmpty { "未分类" }, current == name) { pane.filter(name) }
        }
    }
    if (miuix && choosing) {
        val selected = if (current == null) 0 else folders.indexOf(current) + 1
        BrowserLazySheet("书签分类", { choosing = false }, Modifier.selectableGroup(),
            state = rememberLazyListState(selected)) { finish ->
            items(folders.size + 1) { index ->
                val name = folders.getOrNull(index - 1)
                DialogChoice(name?.ifEmpty { "未分类" } ?: "全部", index == selected) {
                    finish {
                        pane.filter(name)
                        // The folder picker occupies the first position in the strip.
                        pane.folderPosition.requestScrollToItem(if (index == 0) 0 else index + 1)
                        choosing = false
                    }
                }
            }
        }
    }
}

@Composable
private fun BookmarkRows(store: Bookmarks, pane: BookPane, loaded: MutableState<BookmarkPage?>,
    dockSpace: androidx.compose.ui.unit.Dp, underCategories: Boolean, selected: Set<Long>?,
    toggle: (SavedBookmark) -> Unit, homePins: HomePins?, open: (Bookmark) -> Unit, edit: ((SavedBookmark) -> Unit)?) {
    val query = pane.query
    val folder = pane.folder
    val order = pane.order
    val limit = pane.limit
    var page by loaded
    var displayedOrder by remember { mutableStateOf(order) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(order, limit, attempt) {
        loading = true
        failed = false
        val current = page
        if (current == null && query.isNotBlank()) delay(160)
        try {
            // Recover a previous visit in one query. Only a normal continuation
            // reads a single page and checks its boundary against the existing rows.
            val appended = if (current?.more == true && displayedOrder == order &&
                current.items.isNotEmpty() && limit == current.items.size + Bookmarks.PAGE_SIZE) {
                val next = store.browse(query, folder, order, current.items.lastIndex, Bookmarks.PAGE_SIZE + 1)
                ensureActive()
                current.appendIfCurrent(next)
            } else null
            val result = appended ?: store.browse(query, folder, order, 0, limit)
            ensureActive()
            if (displayedOrder != order) pane.position.requestScrollToItem(0)
            displayedOrder = order
            page = result
        } catch (_: SQLException) {
            ensureActive()
            failed = true
        }
        loading = false
    }
    val shown = page
    when {
        failed -> TextButton(onClick = { attempt++ }) { Text("读取失败，点按重试") }
        shown == null -> LibraryLoading()
        shown.items.isEmpty() && shown.unreadable == 0 -> Text(if (query.isBlank()) "还没有书签" else "没有匹配的书签", Modifier.padding(16.dp))
        else -> LibraryRows(pane.position, dockSpace, topSpace = 8.dp, underCategories = underCategories) {
            if (shown.unreadable > 0) item(key = "unreadable") {
                LibraryIssue(shown.unreadable, "书签")
            }
            items(shown.items, key = { it.id }, contentType = { "bookmark" }) { row ->
                BookmarkRow(row.value, { if (selected != null) toggle(row) else open(row.value) },
                    modifier = Modifier.libraryMotion(this), edit = edit?.let { change -> { change(row) } }, homePins = homePins,
                    checked = selected?.contains(row.id), select = { toggle(row) })
            }
            if (shown.more) item(key = "more") {
                TextButton(onClick = pane::more, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
                    Text("加载更多")
                }
            }
        }
    }
}

@Composable
internal fun SavePage(store: Bookmarks, page: Bookmark, dismiss: () -> Unit) {
    var found by remember { mutableStateOf<SavedBookmark?>(null) }
    var ready by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(store, page.url) {
        try {
            found = store.find(page.url)
            ready = true
        } catch (_: SQLException) { failed = true }
    }
    if (failed) BrowserDialog(onDismissRequest = dismiss, title = { Text("无法读取书签") },
        confirmButton = { Action(dismiss, closeOnClick = true) { Text("知道了") } })
    if (ready) BookmarkEditor(store, found, found?.value ?: page, dismiss, dismiss)
}

@Composable
private fun BookmarkEditor(store: Bookmarks, previous: SavedBookmark?, initial: Bookmark,
    saved: () -> Unit, cancel: () -> Unit) {
    var title by remember { mutableStateOf(initial.title) }
    var url by remember { mutableStateOf(initial.url) }
    var folder by remember { mutableStateOf(initial.folder) }
    var busy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val valid = Bookmark.valid(url.trim(), title.trim(), folder.trim())
    fun commit(remove: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val result = if (remove) {
                    if (store.remove(checkNotNull(previous))) BookmarkResult.SAVED else BookmarkResult.STALE
                } else store.save(previous, Bookmark(url.trim(), title.trim(), folder.trim()))
                ensureActive()
                when (result) {
                    BookmarkResult.SAVED -> saved()
                    BookmarkResult.DUPLICATE -> failure = "这个网址已收藏"
                    BookmarkResult.STALE -> failure = "书签已更改，请重新打开"
                }
            } catch (_: SQLException) { failure = "操作失败，请重试" }
            finally { busy = false }
        }
    }
    BrowserDialog(onDismissRequest = { if (!busy) cancel() },
        title = { Text(if (previous == null) "添加书签" else "编辑书签") },
        bodyScrolls = true, text = {
            Column(Modifier.browserVerticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                BrowserField(title, { title = it.take(Bookmark.MAX_TITLE); failure = null }, Modifier.fillMaxWidth(),
                    label = "标题", enabled = !busy, singleLine = true)
                BrowserField(url, { url = it; failure = null }, Modifier.fillMaxWidth(), enabled = !busy, maxLines = 3,
                    label = "网址", isError = !NavigationPolicy.WEB.accepts(url.trim()) || url.trim().length > Bookmark.MAX_URL)
                BrowserField(folder, { folder = it.take(Bookmark.MAX_FOLDER) }, Modifier.fillMaxWidth(), enabled = !busy,
                    label = "文件夹（选填）", singleLine = true)
                if (!valid) Text("请填写标题和完整的网页地址", color = MaterialTheme.colorScheme.error)
                failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (previous != null) TextButton(onClick = { confirm = true }, enabled = !busy) {
                    Text("删除书签", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        dismissButton = { Action(onClick = cancel, enabled = !busy) { Text("取消") } },
        confirmButton = { Action(onClick = { commit(false) }, enabled = valid && !busy, prominent = true) { Text("保存") } })
    if (confirm) BrowserDialog(onDismissRequest = { confirm = false }, title = { Text("删除这条书签？") },
        text = { Text(initial.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        dismissButton = { Action(onClick = { confirm = false }) { Text("取消") } },
        confirmButton = { Action(onClick = { confirm = false; commit(true) }, destructive = true) { Text("删除") } })
}


@Composable
internal fun bookmarkMatches(store: Bookmarks?, query: String): List<SavedBookmark> {
    if (store == null || query.isBlank() || query.length > 256) return emptyList()
    return key(store, query) {
        val result by produceState(emptyList<SavedBookmark>()) {
            delay(180)
            try { value = store.search(query, limit = 3) } catch (_: SQLException) { }
        }
        result
    }
}

@Composable
internal fun BookmarkRow(item: Bookmark, open: () -> Unit, modifier: Modifier = Modifier,
    edit: (() -> Unit)? = null, homePins: HomePins? = null, checked: Boolean? = null, suggestion: Boolean = false,
    select: (() -> Unit)? = null) {
    val subtitle = remember(item.folder, item.origin) {
        if (item.folder.isEmpty()) item.origin.label else item.folder + " · " + item.origin.label
    }
    val action = (if (select != null && checked == null)
        Modifier.combinedClickable(onClick = open, onLongClickLabel = "选择书签", onLongClick = select)
    else Modifier.libraryAction(checked, open)).readOnlyLabel(item.title, subtitle)
    Row(modifier.fillMaxWidth().then(if (checked != null) action else Modifier).heightIn(min = 64.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).then(if (checked == null) action else Modifier)
            .heightIn(min = 64.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OriginIcon(item.origin, Modifier.size(24.dp)) { ToolbarGlyph(BrowserCommand.BOOKMARKS) }
            LibraryCaption(item.title, subtitle, Modifier.weight(1f))
        }
        if (checked != null) LibraryCheck(checked)
        else if (edit != null || homePins != null) Box {
            var expanded by remember(item) { mutableStateOf(false) }
            CommandMenuButton(expanded, { expanded = it }, "书签操作 " + item.title, icon = {
                Icon(painterResource(Icons.drawable.ic_more), null)
            }) {
                if (edit != null) CommandItem("编辑书签", MenuIcons.Outlined.Edit) {
                    expanded = false
                    edit()
                }
                if (homePins != null) CommandItem("添加到主页", ImageVector.vectorResource(R.drawable.ic_add_home)) {
                    expanded = false
                    homePins.add(item.title, item.url)
                }
            }
        } else if (suggestion) Icon(painterResource(R.drawable.ic_bookmark), "书签", Modifier.padding(end = 12.dp))
    }
}
