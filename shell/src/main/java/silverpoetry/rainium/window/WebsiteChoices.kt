package silverpoetry.rainium.window

import silverpoetry.rainium.design.PageFeedback
import silverpoetry.rainium.design.scrollSemantics
import androidx.compose.foundation.lazy.rememberLazyListState
import silverpoetry.rainium.design.BrowserProgress
import silverpoetry.rainium.design.BrowserSearchField
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import silverpoetry.rainium.address.WebAddress
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.design.BrowserDialog
import silverpoetry.rainium.design.DialogChoice

private fun String.displaySite() = WebAddress.parse(this)?.let { it.scheme + "://" + it.authority } ?: this

private sealed interface Choice {
    val origin: String
    val title: String
    val subtitle: String
    val allow: Boolean
    data class Web(val row: WebsiteRule) : Choice {
        override val origin = row.origin
        override val title = row.feature.label
        override val allow = row.decision == SiteRule.ALLOW
        override val subtitle = when {
            row.automatic -> "已自动阻止"
            row.decision == SiteRule.ASK -> "使用时询问"
            allow -> "允许"
            else -> "拒绝"
        } + if (row.secondary.isNotEmpty() && row.secondary != "*" && row.secondary != origin) " · 嵌入于 " + row.secondary.displaySite() else ""
    }
    data class App(val row: AppDecision, val appName: String?) : Choice {
        override val origin = row.link.origin
        override val title = appName ?: row.link.recipient.ifBlank { "系统选择应用" }
        override val allow = row.choice == SiteRule.ALLOW
        override val subtitle = (if (!allow) "拒绝" else if (appName == null) "应用已变更，需重新确认" else "允许") +
            " · " + row.link.scheme + "://"
    }
}

@Suppress("DEPRECATION")
private fun appLabel(manager: android.content.pm.PackageManager, row: AppDecision): String? {
    if (row.link.recipient.isEmpty()) return null
    return try {
        val info = manager.getPackageInfo(row.link.recipient, 0)
        if (info.firstInstallTime != row.installed) return null
        info.applicationInfo?.loadLabel(manager)?.toString()?.filterNot {
            it.isISOControl() || it.category == CharCategory.FORMAT
        }?.take(48)
    } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
        null
    } catch (_: RuntimeException) { null }
}

private class ChoiceGroup(val origin: String, val values: List<Choice>) {
    val label = origin.displaySite()
    val latest = values.maxOf { (it as? Choice.App)?.row?.modified ?: 0L }
}

private data class Revocation(val title: String, val values: List<Choice>, val block: Boolean = false)

@Composable
internal fun WebsiteChoices(page: DataPage, profile: BrowsingData, actions: BrowserActions, modifier: Modifier) {
    if (page == DataPage.OPEN_APPS) {
        WebsiteRecords(true, profile, actions, modifier)
        return
    }
    var selected by remember(profile) { mutableIntStateOf(0) }
    Column(modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsTabs(listOf("默认权限", "单独设置的网站"), selected) { selected = it }
        if (selected == 0) PermissionSettings(profile, Modifier.weight(1f))
        else WebsiteRecords(false, profile, actions, Modifier.weight(1f))
    }
}

@Composable
private fun WebsiteRecords(apps: Boolean, profile: BrowsingData, actions: BrowserActions, modifier: Modifier) {
    val page = if (apps) DataPage.OPEN_APPS else DataPage.PERMISSIONS
    val store = actions.appDecisions
    val context = LocalContext.current.applicationContext
    val colors = MaterialTheme.colorScheme
    var items by remember(page, profile) { mutableStateOf<List<Choice>?>(null) }
    var revision by remember(page) { mutableIntStateOf(0) }
    var failed by remember(page) { mutableStateOf(false) }
    val feedback = remember(page) { PageFeedback() }
    var query by remember(page) { mutableStateOf("") }
    var editing by remember(page, profile) { mutableStateOf<WebsiteRule?>(null) }
    var confirmation by remember(page) { mutableStateOf<Revocation?>(null) }
    LaunchedEffect(page, revision, profile, actions.profileData.revision) {
        failed = false
        if (apps) {
            items = withContext(Dispatchers.IO) {
                val manager = context.packageManager
                // PackageManager calls cross a process boundary. Cache even absent
                // labels for this read, without carrying a decision across reinstalls.
                val labels = mutableMapOf<Pair<String, Long>, String?>()
                store?.entries().orEmpty().map { row ->
                    ensureActive()
                    val key = row.link.recipient to row.installed
                    if (key !in labels) labels[key] = appLabel(manager, row)
                    Choice.App(row, labels[key])
                }
            }
        } else {
            val result = mutableListOf<Choice>()
            for (feature in SiteFeature.entries) {
                yield()
                val values = profile.exceptions(feature)
                if (values == null) {
                    failed = true
                    items = null
                    return@LaunchedEffect
                }
                if (values.isNotEmpty()) result.addAll(withContext(Dispatchers.Default) {
                    values.map { ensureActive(); Choice.Web(it) }
                })
            }
            items = result
        }
    }
    val all = items.orEmpty()
    val term = query.trim()
    var groups by remember(all, term, apps) { mutableStateOf<List<ChoiceGroup>?>(null) }
    LaunchedEffect(all, term, apps) {
        if (all.isEmpty()) return@LaunchedEffect
        groups = withContext(Dispatchers.Default) {
            val matches = linkedMapOf<String, MutableList<Choice>>()
            for (row in all) {
                ensureActive()
                if (term.isEmpty() || row.origin.contains(term, true) || row.title.contains(term, true) ||
                    row.subtitle.contains(term, true) || (row is Choice.App && row.row.link.recipient.contains(term, true))) {
                    matches.getOrPut(row.origin) { mutableListOf() }.add(row)
                }
            }
            val sorted = matches.map { (origin, values) ->
                ensureActive()
                ChoiceGroup(origin, values)
            }
            // Keep the most recent matching app decision within reach.
            if (apps) sorted.sortedByDescending { it.latest } else sorted.sortedBy { it.origin }
        }
    }
    val shown = groups.orEmpty()
    val filtering = all.isNotEmpty() && groups == null
    val groupScroll = rememberLazyListState()
    feedback.Host(modifier) { layer ->
        LazyColumn(state = groupScroll, modifier = layer.fillMaxSize().scrollSemantics(groupScroll),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (apps) item {
                Text("网页链接默认在浏览器中打开。主动点击打开应用时才会询问，移除记录后恢复询问。无痕模式不使用这些记录。",
                    Modifier.padding(horizontal = 8.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            if (failed) item {
                TextButton({ revision++ }) { Text("暂时无法读取，重试") }
            } else if (items == null) item { BrowserProgress(Modifier.fillMaxWidth()) }
            if (all.isNotEmpty()) item {
                BrowserSearchField(query, { query = it.take(100) },
                    if (apps) "查找网站或应用" else "查找网站或权限")
                Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (filtering) "正在查找…" else "共 " + shown.size + " 个网站", Modifier.weight(1f), color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.labelLarge)
                    if (query.isBlank()) TextButton({
                        confirmation = Revocation(if (apps) "清除所有应用跳转记录？" else "让所有网站恢复默认权限？", all)
                    }) { Text(if (apps) "清除全部" else "重置全部") }
                }
            }
            if (items != null && !filtering && shown.isEmpty()) item {
                Text(when {
                    query.isNotBlank() -> "没有匹配的记录"
                    apps -> "还没有记住的应用跳转选择"
                    else -> "在网页菜单的「网站设置」里单独修改权限后，会显示在这里。"
                }, Modifier.padding(12.dp), style = MaterialTheme.typography.bodyLarge)
            }
            items(shown, key = { it.origin }, contentType = { "site" }) { group ->
                val rows = group.values
                Surface(color = colors.surfaceContainerLowest, shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp).heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(group.label, Modifier.weight(1f), color = colors.primary,
                                style = MaterialTheme.typography.titleSmall)
                            if (rows.size > 1 && query.isBlank()) TextButton({
                                confirmation = Revocation(if (apps) "移除此网站的跳转记录？" else "重置此网站的权限？", rows)
                            }, modifier = Modifier.semantics {
                                contentDescription = (if (apps) "移除跳转 " else "重置权限 ") + group.label
                            }) { Text(if (apps) "移除此站" else "重置此站") }
                        }
                        rows.forEach { row ->
                            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = colors.outlineVariant.copy(.45f))
                            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(row.title, style = MaterialTheme.typography.titleMedium)
                                    Text(row.subtitle, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                                    if (row is Choice.App && row.appName != null)
                                        Text(row.row.link.recipient, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                }
                                val subject = group.label + "，" + row.title + "，" + row.subtitle
                                if (apps && row.allow) TextButton({
                                    confirmation = Revocation("拒绝打开该应用？", listOf(row), block = true)
                                }, modifier = Modifier.semantics {
                                    contentDescription = "拒绝跳转 " + subject
                                }) { Text("拒绝") }
                                val entry = (row as? Choice.Web)?.row
                                if (entry != null && entry.feature.permission && !entry.automatic &&
                                    (entry.secondary.isEmpty() || entry.secondary == "*" || entry.secondary == entry.origin)) {
                                    TextButton({ editing = entry }, modifier = Modifier.semantics {
                                        contentDescription = "更改权限 " + subject
                                    }) { Text("更改") }
                                } else TextButton({
                                    confirmation = Revocation(if (apps) "恢复每次询问？" else "重置这项权限？", listOf(row))
                                }, modifier = Modifier.semantics {
                                    contentDescription = (if (apps) "移除跳转 " else "重置权限 ") + subject
                                }) { Text(if (apps) "移除" else "重置") }
                            }
                        }
                    }
                }
            }
        }
    }
    editing?.let { entry ->
        val feature = entry.feature
        val inherited = remember(entry, profile) { profile.permissionDefaults()?.get(feature) }
        BrowserDialog(onDismissRequest = { editing = null }, title = { Text(feature.label) },
            text = {
                Column {
                    Text(entry.origin.displaySite(), style = MaterialTheme.typography.bodyMedium)
                    if (inherited == null || inherited.managed) {
                        Text("此权限无法修改", style = MaterialTheme.typography.bodySmall)
                    } else {
                        val choices = siteChoices(feature, inherited.rule, entry.decision,
                            "已允许".takeIf { entry.decision == SiteRule.ALLOW })
                        choices.forEach { (rule, label) ->
                            DialogChoice(label, entry.decision == rule) {
                                editing = null
                                if (rule != entry.decision) {
                                    val ok = profile.changeException(entry, rule)
                                    feedback.show(if (ok) "已更改" else "无法更改，请检查最新设置")
                                    revision++
                                }
                            }
                        }
                    }
                }
            }, confirmButton = { Action(onClick = { editing = null }) { Text("取消") } })
    }
    confirmation?.let { change ->
        val selected = change.values
        val first = selected.first()
        BrowserDialog(onDismissRequest = { confirmation = null }, title = { Text(change.title) },
            text = { Text(buildString {
                val sameSite = selected.all { it.origin == first.origin }
                if (sameSite) append(first.origin.displaySite()).append("\n")
                if (selected.size == 1) append(first.title).append(" · ").append(first.subtitle).append("\n")
                else append("共 ").append(selected.size).append(" 项\n")
                append(when {
                    change.block -> "此网站的同类链接不会再打开该应用。"
                    apps -> "再次点击相关链接时，浏览器会重新询问。"
                    else -> "恢复网站默认设置。部分更改需要刷新网页。"
                })
            }) }, dismissButton = { Action({ confirmation = null }) { Text("取消") } },
            confirmButton = { Action({
                confirmation = null
                val ok = if (apps && store != null) {
                    val entries = selected.filterIsInstance<Choice.App>().map { it.row }
                    if (entries.isEmpty() || entries.any { store.find(it.link) != it }) false
                    else if (change.block) {
                        val row = entries.single()
                        store.remember(row.copy(choice = SiteRule.BLOCK, modified = System.currentTimeMillis()))
                        store.find(row.link)?.choice == SiteRule.BLOCK
                    } else entries.all { store.forget(it) }
                } else {
                    val values = selected.filterIsInstance<Choice.Web>().mapTo(linkedSetOf()) { it.row }
                    profile.reset(values) == ClearingResult.FINISHED
                }
                feedback.show(when {
                    !ok -> "记录已变化或受管理，请检查最新列表。"
                    change.block -> "已拒绝打开应用"
                    apps -> "已恢复每次询问"
                    else -> "已恢复网站默认设置"
                })
                revision++
            }, prominent = true) { Text(if (change.block) "确认拒绝" else if (apps) "确认移除" else "确认重置") } })
    }
}
