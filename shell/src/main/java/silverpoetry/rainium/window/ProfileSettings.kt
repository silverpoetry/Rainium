package silverpoetry.rainium.window

import top.yukonga.miuix.kmp.nav.core.NavKey
import silverpoetry.rainium.design.browserVerticalScroll
import silverpoetry.rainium.design.scrollSemantics
import androidx.compose.foundation.lazy.rememberLazyListState

import silverpoetry.rainium.design.BrowserButton
import silverpoetry.rainium.design.LocalMiuix
import silverpoetry.rainium.design.MiuixChoice
import silverpoetry.rainium.design.CheckboxSetting
import silverpoetry.rainium.design.BrowserProgress
import silverpoetry.rainium.design.BrowserSearchField
import silverpoetry.rainium.design.BrowserDialog
import silverpoetry.rainium.design.CommandMenu
import silverpoetry.rainium.design.CommandChoice
import android.database.SQLException
import android.text.format.Formatter
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.design.R as Icons

internal enum class DataPage(val label: String) : NavKey {
    PRIVATE("无痕模式"), PERMISSIONS("网站权限"), OPEN_APPS("打开其他应用"), RESET("恢复默认设置"),
    CLEAR("清除浏览数据"), STORAGE("网站存储"), EXPORT("导出备份"), IMPORT("导入备份")
}

@Composable
internal fun ProfileSettings(actions: BrowserActions, destination: DataPage?, back: (() -> Unit)?,
                             route: (DataPage?) -> Unit, modifier: Modifier) {
    SettingsStack(destination, modifier, onBack = { route(null) },
        index = { DataSettingsPage(actions, null, back, route) },
        detail = { page -> DataSettingsPage(actions, page, { route(null) }, route) })
}

@Composable
private fun DataSettingsPage(
    actions: BrowserActions, page: DataPage?, back: (() -> Unit)?, route: (DataPage?) -> Unit
) {
    val profile = actions.profileData
    val current = profile.profile
    val title = page?.label ?: SettingPage.DATA.title
    SettingsPageFrame(title, if (page == null) "返回设置" else "返回隐私与数据", back,
        scrollState = if (page == null || page == DataPage.PRIVATE) rememberScrollState() else null,
        glassEnabled = actions.options[Option.DOCK_BLUR],
        modifier = Modifier.semantics { paneTitle = title }) {
        val bounds = Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = silverpoetry.rainium.design.preferenceGutter)
        if (page == null || page == DataPage.PRIVATE) {
            Column(bounds.padding(
                top = if (LocalMiuix.current && back != null) 16.dp else 0.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)) {
                if (page == DataPage.PRIVATE) {
                    PrivateSettings(actions)
                    return@Column
                }
                SettingsGroup("浏览偏好") {
                    SettingLink(DataPage.PRIVATE.label, "书签、历史记录、主页图标和扩展", R.drawable.ic_history) {
                        route(DataPage.PRIVATE)
                    }
                }
                if (current == null) {
                    Text("请切换到普通标签页后管理其他浏览数据。", Modifier.padding(horizontal = 12.dp),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    return@Column
                }
                SettingsGroup("网站与应用") {
                    SettingLink(DataPage.PERMISSIONS.label, "位置、摄像头、通知和单独设置的网站", R.drawable.ic_site) {
                        route(DataPage.PERMISSIONS)
                    }
                    if (actions.appDecisions != null) {
                        SettingLink(DataPage.OPEN_APPS.label, "管理允许或拒绝跳转的记录", R.drawable.ic_open_in_new) {
                            route(DataPage.OPEN_APPS)
                        }
                    }
                }
                SettingsGroup("本机数据") {
                    SettingLink(DataPage.CLEAR.label, "历史记录、缓存、Cookie 和网站权限", R.drawable.ic_history) {
                        profile.acknowledge()
                        route(DataPage.CLEAR)
                    }
                    SettingLink(DataPage.STORAGE.label, "查看网站占用的空间，按网站清理", R.drawable.ic_site) {
                        profile.acknowledge()
                        route(DataPage.STORAGE)
                    }
                }
                if (actions.transfer != null) SettingsGroup("备份与迁移") {
                    SettingLink(DataPage.EXPORT.label, "将所选资料保存到 ZIP 文件", R.drawable.ic_export) {
                        route(DataPage.EXPORT)
                    }
                    SettingLink(DataPage.IMPORT.label, "检查备份，选择要恢复的资料", R.drawable.ic_import) {
                        route(DataPage.IMPORT)
                    }
                }
                if (actions.transfer is SettingsReset) SettingsGroup("重置") {
                    SettingLink(DataPage.RESET.label, "按类别还原，保留浏览资料和扩展", R.drawable.ic_reset) {
                        route(DataPage.RESET)
                    }
                }
                DataResponse(profile)
                Text("卸载会移除本机的书签、历史和设置。保存在公共目录里的下载文件和系统密码会保留。",
                    Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else if (current == null) {
            Text("请切换到普通标签页后管理浏览数据。", bounds.padding(top = 16.dp))
        } else when (page) {
            DataPage.PERMISSIONS, DataPage.OPEN_APPS ->
                WebsiteChoices(page, current, actions, bounds.weight(1f))
            DataPage.RESET -> RestoreDefaults(actions, bounds.weight(1f))
            DataPage.STORAGE -> SiteStorage(profile, current, bounds.weight(1f))
            DataPage.EXPORT, DataPage.IMPORT -> actions.transfer?.let {
                BackupPage(actions, it, page == DataPage.IMPORT, bounds.weight(1f))
            }
            DataPage.CLEAR -> ClearDataPage(profile, current, bounds.weight(1f))
            DataPage.PRIVATE -> Unit // Rendered without requiring a regular profile.
        }
    }
}

@Composable
private fun DataResponse(data: ProfileDataActions) {
    val result = data.result
    if (data.busy) BrowserProgress(Modifier.fillMaxWidth().padding(vertical = 8.dp))
    else if (result != null) Text(result,
        Modifier.padding(horizontal = 12.dp, vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun PeriodMenu(period: DataPeriod, enabled: Boolean, change: (DataPeriod) -> Unit) {
    if (LocalMiuix.current) {
        MiuixChoice("时间范围", remember { DataPeriod.entries.map { it.label } }, period.ordinal, enabled) {
            change(DataPeriod.entries[it])
        }
        return
    }
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.fillMaxWidth().clickable(enabled, onClickLabel = "选择时间范围", role = Role.DropdownList) { menu = true }
            .heightIn(min = 60.dp).padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("时间范围", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(period.label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
            Icon(painterResource(Icons.drawable.ic_arrow), null, Modifier.padding(start = 8.dp).size(18.dp))
        }
        CommandMenu(menu, { menu = false }) {
            DataPeriod.entries.forEach { item ->
                CommandChoice(item.label, item == period) { menu = false; change(item) }
            }
        }
    }
}

private val DataCategory.title: String get() = when (this) {
    DataCategory.HISTORY -> "浏览历史"
    DataCategory.CACHE -> "缓存的图片和文件"
    DataCategory.SITES -> "Cookie 和网站数据"
    DataCategory.PERMISSIONS -> "网站权限"
}

@Composable
internal fun historyCount(history: VisitHistory?, period: DataPeriod, revision: Int): String? {
    val label by produceState<String?>(null, history, period, revision) {
        value = null
        if (history != null) value = try {
            history.countSince(period.since(System.currentTimeMillis())).toString() + " 条记录"
        } catch (_: SQLException) { "无法读取历史条数" }
    }
    return label
}

@Composable
private fun ClearDataPage(data: ProfileDataActions, profile: BrowsingData, modifier: Modifier) {
    var period by rememberSaveable { mutableStateOf(DataPeriod.HOUR) }
    var selected by remember { mutableStateOf(setOf(DataCategory.HISTORY)) }
    var confirm by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val estimates = remember(profile, period, data.revision) { mutableStateMapOf<DataCategory, String>() }
    DisposableEffect(profile, period, estimates) {
        val subscriptions = listOf(DataCategory.CACHE, DataCategory.SITES).mapNotNull { type ->
            profile.estimate(period, type) { estimates[type] = it }
        }
        onDispose { subscriptions.forEach { it.close() } }
    }
    val count = historyCount(data.history, period, data.revision)
    Column(modifier.browserVerticalScroll(rememberScrollState()).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
            PeriodMenu(period, !data.busy) { period = it; data.acknowledge() }
        }
        SettingsGroup("要清除的内容") {
            DataCategory.entries.forEach { category ->
                val summary = when (category) {
                    DataCategory.HISTORY -> listOfNotNull(count, if (period == DataPeriod.ALL)
                        "包括最近关闭的标签和无法恢复的旧标签副本" else "包括同期最近关闭的标签记录").joinToString("，")
                    DataCategory.CACHE -> estimates[category] ?: "再次访问时需要重新加载"
                    DataCategory.SITES -> listOfNotNull(estimates[category], "可能退出登录并移除网站离线数据").joinToString("，")
                    DataCategory.PERMISSIONS -> "重置网站权限、内容设置和打开其他应用的选择"
                }
                val checked = category in selected
                CheckboxSetting(category.title, summary, checked, enabled = !data.busy) {
                    selected = if (it) selected + category else selected - category
                    data.acknowledge()
                }
            }
        }
        Text("保留书签、打开的标签页、已下载的文件和系统里的密码。", Modifier.padding(horizontal = 12.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        DataResponse(data)
        BrowserButton(onClick = { confirm = true }, enabled = selected.isNotEmpty() && !data.busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) { Text("清除所选数据") }
    }
    if (confirm) BrowserDialog(onDismissRequest = { confirm = false },
        title = { Text("清除" + period.label + "的数据？") },
        text = { Text("将清除" + selected.sortedBy { it.ordinal }.joinToString("、") { it.title } +
            if (DataCategory.SITES in selected) "。你可能需要重新登录网站。此操作无法撤销。" else "。此操作无法撤销。") },
        dismissButton = { Action({ confirm = false }) { Text("取消") } },
        confirmButton = { Action({
            confirm = false
            val choice = selected
            val range = period
            scope.launch { data.clear(range, choice) }
        }, destructive = true) { Text("清除") } })
}

private class SiteMatches(val sites: List<StoredSite>, val bytes: Long)

@Composable
private fun SiteStorage(actions: ProfileDataActions, profile: BrowsingData, modifier: Modifier) {
    var refresh by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<StoredSite?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var rows by remember(profile, refresh, actions.revision) { mutableStateOf<List<StoredSite>?>(null) }
    var failed by remember(profile, refresh, actions.revision) { mutableStateOf(false) }
    LaunchedEffect(profile, refresh, actions.revision) {
        val sites = kotlin.coroutines.suspendCoroutine<List<StoredSite>?> { continuation ->
            profile.listSites { continuation.resumeWith(Result.success(it)) }
        }
        if (sites == null) failed = true else rows = withContext(Dispatchers.Default) {
            sites.sortedWith(compareByDescending<StoredSite> { it.bytes }.thenByDescending { it.cookies }.thenBy { it.host })
        }
    }
    val all = rows
    val term = query.trim()
    // Never leave an old, actionable list attached to a new query.
    var result by remember(all, term) { mutableStateOf<SiteMatches?>(null) }
    LaunchedEffect(all, term) {
        if (all == null) return@LaunchedEffect
        result = withContext(Dispatchers.Default) {
            var bytes = 0L
            val matches = if (term.isEmpty()) null else ArrayList<StoredSite>()
            for (site in all) {
                ensureActive()
                if (matches == null || site.host.contains(term, ignoreCase = true)) {
                    matches?.add(site)
                    bytes += site.bytes
                }
            }
            SiteMatches(matches ?: all, bytes)
        }
    }
    val current = result
    val format = { size: Long -> Formatter.formatShortFileSize(context, size) }
    Column(modifier) {
        BrowserSearchField(query, { query = it.take(255) }, "查找网站")
        DataResponse(actions)
        when {
            failed -> TextButton({ refresh++ }) { Text("读取失败，重新加载") }
            current == null -> BrowserProgress(Modifier.fillMaxWidth().padding(vertical = 12.dp))
            else -> {
                val shown = current.sites
                val total = current.bytes
                Text(if (shown.isEmpty()) {
                    if (query.isBlank()) "暂无网站数据" else "没有匹配的网站"
                } else shown.size.toString() + " 个网站 · " + format(total),
                    Modifier.padding(start = 12.dp, top = 14.dp, bottom = 10.dp), style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                val siteScroll = rememberLazyListState()
                LazyColumn(state = siteScroll,
                    modifier = Modifier.scrollSemantics(siteScroll).weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp),
                    contentPadding = PaddingValues(bottom = 20.dp)) {
                    items(shown, key = { it.host }) { site ->
                        Surface(onClick = { selected = site }, enabled = !actions.busy, shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                            Row(Modifier.fillMaxWidth().heightIn(min = 70.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Text(site.host, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                                    Text(format(site.bytes) + " · " + site.cookies + " 个 Cookie",
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text("清理", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }
    selected?.let { site ->
        BrowserDialog(onDismissRequest = { selected = null },
            title = { Text("清除网站数据？") },
            text = { Text(site.host + "\n\n将删除 Cookie 和网站存储，可能需要重新登录。同一主机不同端口的网页也会受影响。书签和保存的密码会保留。") },
            dismissButton = { Action({ selected = null }) { Text("取消") } },
            confirmButton = { Action({
                selected = null
                scope.launch { actions.remove(site) }
            }, destructive = true) { Text("清除") } })
    }
}
