package silverpoetry.rainium.window

import silverpoetry.rainium.design.readOnlyLabel
import silverpoetry.rainium.design.preferenceGutter
import silverpoetry.rainium.design.BrowserDialog
import silverpoetry.rainium.design.CommandChoiceGroup
import silverpoetry.rainium.design.LocalMiuix
import silverpoetry.rainium.design.CommandMenuButton
import silverpoetry.rainium.design.CommandItem
import silverpoetry.rainium.design.CommandDivider
import androidx.compose.material.icons.Icons as MenuIcons
import androidx.compose.material.icons.outlined.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import silverpoetry.rainium.design.PreferenceHeading
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import silverpoetry.rainium.browser.BrowserCommand
import silverpoetry.rainium.browser.Visit
import silverpoetry.rainium.browser.DataCategory
import silverpoetry.rainium.browser.DataPeriod
import silverpoetry.rainium.browser.VisitHistory
import silverpoetry.rainium.browser.VisitPage
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun historyMatches(store: VisitHistory?, query: String): List<Visit> {
    if (store == null || query.isBlank() || query.length > 256) return emptyList()
    return key(query, store) {
        val result by produceState(emptyList<Visit>()) {
            delay(180)
            try { value = store.find(query, 3) } catch (_: android.database.SQLException) { }
        }
        result
    }
}

private val shortTime = DateTimeFormatter.ofPattern("HH:mm")
private val fullTime = DateTimeFormatter.ofPattern("MM-dd HH:mm")
private val monthLabel = DateTimeFormatter.ofPattern("yyyy年M月")
private val visitTime = DateTimeFormatter.ofPattern("M/d HH:mm")

internal fun historyStamp(date: java.time.LocalDateTime, today: java.time.LocalDate): String =
    when (date.toLocalDate()) {
        today -> "今天 " + date.format(shortTime)
        today.minusDays(1) -> "昨天 " + date.format(shortTime)
        else -> date.format(visitTime)
    }


private class VisitLine(val visit: Visit, val time: String) {
    val title = visit.title.ifBlank { visit.host }
    val detail = if (visit.title.isBlank()) time else visit.host + "  ·  " + time
}

/** Session-local display data. Do the zone conversion once per record, off the UI thread. */
private class HistoryContent(val page: VisitPage, val groups: Map<String, List<VisitLine>>)

private suspend fun VisitPage.present(bySite: Boolean): HistoryContent = withContext(Dispatchers.Default) {
    val zone = ZoneId.systemDefault()
    val today = java.time.LocalDate.now(zone)
    val groups = linkedMapOf<String, MutableList<VisitLine>>()
    for (visit in items) {
        ensureActive()
        val date = Instant.ofEpochMilli(visit.time).atZone(zone)
        val label = if (bySite) visit.host else date.format(monthLabel)
        val stamp = if (bySite) date.format(fullTime) else historyStamp(date.toLocalDateTime(), today)
        groups.getOrPut(label) { ArrayList() }.add(VisitLine(visit, stamp))
    }
    HistoryContent(this@present, groups)
}

@Composable
internal fun VisitRow(visit: Visit, open: () -> Unit) {
    val line = remember(visit) {
        VisitLine(visit, Instant.ofEpochMilli(visit.time).atZone(ZoneId.systemDefault()).format(fullTime))
    }
    VisitRow(line, open)
}

@Composable
private fun VisitRow(line: VisitLine, open: () -> Unit, modifier: Modifier = Modifier,
    remove: (() -> Unit)? = null, homePins: HomePins? = null, checked: Boolean? = null, select: (() -> Unit)? = null) {
    val visit = line.visit
    val colors = MaterialTheme.colorScheme
    val hasMenu = checked == null && (remove != null || homePins != null)
    val label = Modifier.readOnlyLabel(line.title, line.detail)
    Row(modifier.fillMaxWidth().libraryAction(checked, open, select)
        .then(if (hasMenu) Modifier else label).heightIn(min = 64.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        OriginIcon(visit.origin, Modifier.size(24.dp)) {
            Icon(painterResource(R.drawable.ic_history), null, tint = colors.onSurfaceVariant)
        }
        LibraryCaption(line.title, if (visit.title.isBlank()) "" else visit.host,
            Modifier.weight(1f).then(if (hasMenu) label else Modifier), line.time)
        if (checked != null) LibraryCheck(checked)
        else if (hasMenu) Box {
            var expanded by remember(visit.id) { mutableStateOf(false) }
            CommandMenuButton(expanded, { expanded = it }, "记录操作", icon = {
                Icon(painterResource(silverpoetry.rainium.design.R.drawable.ic_more), null)
            }) {
                if (homePins != null) CommandItem("添加到主页", ImageVector.vectorResource(R.drawable.ic_add_home)) {
                    expanded = false
                    homePins.add(visit.title, visit.url)
                }
                if (remove != null) CommandItem("删除记录", MenuIcons.Outlined.DeleteOutline, destructive = true) {
                    expanded = false
                    remove()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HistoryPanel(actions: BrowserActions, ui: LibraryInteraction, store: VisitHistory, open: (Visit) -> Unit, dismiss: () -> Unit, homePins: HomePins?) {
    val readOnly = !actions.regularPage
    val profile = actions.profileData
    var period by remember { mutableStateOf(DataPeriod.HOUR) }
    val pane = actions.library.visits
    val query = pane.query
    var revision by remember { mutableIntStateOf(0) }
    val visitsRevision = actions.visitsRevision
    val count = pane.limit
    var loaded by remember(store, query, revision, count, profile.revision, visitsRevision) { mutableStateOf<VisitPage?>(null) }
    var result by remember(store, query) { mutableStateOf<HistoryContent?>(null) }
    val visible = result
    val page = visible?.page
    val visits = page?.items
    val bySite = pane.bySite
    var selecting by ui.selecting
    var picked by remember { mutableStateOf(emptySet<String>()) }
    fun pick(id: String) { picked = if (id in picked) picked - id else picked + id }
    fun finish() { selecting = false; picked = emptySet() }
    var confirm by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun delete(id: String?) {
        if (!actions.regularPage) return
        scope.launch {
            try {
                if (id == null && selecting) {
                    store.removeMany(picked)
                    finish()
                } else if (id == null) {
                    profile.clear(period, setOf(DataCategory.HISTORY))
                } else store.remove(id)
                revision++
            } catch (_: android.database.SQLException) { failed = true }
        }
    }
    LaunchedEffect(store, query, revision, count, profile.revision, bySite, visitsRevision) {
        try {
            val rows = loaded ?: run {
                if (query.isNotBlank()) delay(150)
                store.browse(query, count).also {
                    ensureActive()
                    loaded = it
                }
            }
            result = rows.present(bySite)
            failed = false
        } catch (_: android.database.SQLException) {
            ensureActive()
            failed = true
        }
    }
    var more by remember { mutableStateOf(false) }
    CollectionPage(true, actions, ui, if (selecting) ::finish else dismiss,
        if (selecting) "已选择${picked.size}项" else null, header = { compact ->
            if (selecting) {
                val rows = visits.orEmpty()
                val all = rows.isNotEmpty() && rows.all { it.id in picked }
                LibrarySelectAll(rows.isNotEmpty(), all) {
                    val batch = rows.mapTo(mutableSetOf()) { it.id }
                    picked = if (all) picked - batch else picked + batch
                }
            } else Box(Modifier.libraryControl(compact)) {
                CommandMenuButton(more, { more = it }, "历史记录选项", icon = {
                    if (LocalMiuix.current) Icon(MenuIcons.Outlined.MoreVert, null)
                    else Icon(painterResource(silverpoetry.rainium.design.R.drawable.ic_more), null)
                }) {
                    if (LocalMiuix.current) {
                        CommandChoiceGroup("分组方式", ImageVector.vectorResource(R.drawable.ic_folder),
                            listOf("按日期分组", "按网站分组"), if (bySite) 1 else 0) { index ->
                            if ((index == 1) != bySite) pane.regroup()
                            more = false
                        }
                    } else CommandItem(if (bySite) "按日期分组" else "按网站分组",
                        if (bySite) MenuIcons.Outlined.CalendarToday else MenuIcons.Outlined.Language) {
                        pane.regroup(); more = false
                    }
                    if (!readOnly) {
                        CommandItem("选择记录", MenuIcons.Outlined.Checklist, enabled = !visits.isNullOrEmpty()) {
                            selecting = true; more = false
                        }
                        CommandDivider()
                        CommandItem("按时间清除", MenuIcons.Outlined.DeleteOutline,
                            enabled = !profile.busy && profile.profile != null, destructive = true) {
                            confirm = true; more = false
                        }
                    }
                }
            }
        }, selectionActions = {
            TextButton(onClick = { confirm = true }, enabled = picked.isNotEmpty(),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                Text("删除")
            }
        }) { dockSpace ->
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = preferenceGutter)) {
            if (!readOnly && !selecting && actions.panel == BrowserCommand.HISTORY) profile.result?.let { message ->
                LaunchedEffect(message) {
                    ui.feedback.show(message)
                    if (profile.result == message) profile.acknowledge()
                }
            }
            when {
                failed -> TextButton({ revision++ }) { Text("无法访问浏览历史，点按重试") }
                visible == null || page == null -> LibraryLoading()
                page.items.isEmpty() && page.unreadable == 0 -> Text(if (query.isBlank()) "暂无浏览历史" else "未找到记录", Modifier.padding(16.dp))
                else -> LibraryRows(pane.position, dockSpace, grouped = true) {
                    if (page.unreadable > 0) item(key = "unreadable") {
                        LibraryIssue(page.unreadable, "历史记录")
                    }
                    for ((label, group) in visible.groups) {
                        item(key = "group:$label", contentType = "group") {
                            val title = Modifier.libraryMotion(this).padding(top = 12.dp)
                            if (LocalMiuix.current) PreferenceHeading(label, title)
                            else Text(label, title.padding(horizontal = 16.dp, vertical = 10.dp).semantics { heading() },
                                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                        }
                        itemsIndexed(group, key = { _, line -> "visit:" + line.visit.id }, contentType = { _, _ -> "visit" }) { index, line ->
                            val start = if (index == 0) 18.dp else 0.dp
                            val end = if (index == group.lastIndex) 18.dp else 0.dp
                            val row = Modifier.libraryMotion(this).then(if (start == end && start == 0.dp) Modifier
                                else Modifier.clip(RoundedCornerShape(start, start, end, end)))
                                .background(MaterialTheme.colorScheme.surface)
                            val visit = line.visit
                            VisitRow(line, { if (selecting) pick(visit.id) else open(visit) },
                                modifier = row, select = if (readOnly) null else ({ picked = setOf(visit.id); selecting = true }),
                                remove = if (readOnly) null else ({ delete(visit.id) }), homePins = homePins,
                                checked = if (selecting) visit.id in picked else null)
                        }
                    }
                    if (page.more && count < VisitHistory.MAX_ENTRIES) item(key = "more") {
                        TextButton(onClick = pane::more, modifier = Modifier.fillMaxWidth()) { Text("显示更多") }
                    }
                }
            }
        }
    }
    if (confirm) BrowserDialog(onDismissRequest = { confirm = false },
        title = { Text(if (selecting) "删除选中的 ${picked.size} 条记录？" else "清除浏览历史？") },
        text = {
            Column {
                if (!selecting) {
                    PeriodMenu(period, !profile.busy) { period = it }
                    val label = historyCount(store, period, profile.revision)
                    Text((label?.let { it + "。" } ?: "") + "按全部历史计算，包括同期最近关闭的标签记录。")
                    Spacer(Modifier.height(8.dp))
                }
                Text("已打开的标签页和网站登录状态会保留。")
            }
        },
        confirmButton = { Action(onClick = { confirm = false; delete(null) }, destructive = true, closeOnClick = true) { Text(if (selecting) "删除" else "清除") } },
        dismissButton = { Action(onClick = { confirm = false }) { Text("取消") } })
}
