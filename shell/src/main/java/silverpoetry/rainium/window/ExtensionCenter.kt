package silverpoetry.rainium.window

import top.yukonga.miuix.kmp.nav.core.NavKey
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.design.BrowserDialog
import silverpoetry.rainium.design.preferenceGutter
import silverpoetry.rainium.design.R as Icons

internal class ExtensionManager(val actions: BrowserActions) {
    var inventory by mutableStateOf<ExtensionInventory?>(null)
    var revision by mutableIntStateOf(0)
    var error by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false)

    fun perform(change: () -> Boolean) {
        if (busy) return
        busy = true
        error = if (change()) null else "未能更改扩展，请重试"
        revision++
    }

    fun grant(entry: ManagedExtension, value: Boolean) = perform {
        actions.setPrivateAccess(entry.item, value)
    }
}

@Composable
internal fun rememberExtensionManager(actions: BrowserActions): ExtensionManager {
    val manager = remember(actions) { ExtensionManager(actions) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(manager, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) manager.revision++
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    // A native decision (e.g. undoing a new-tab override) can disable an
    // extension without leaving this page. Observe the prompt boundary only.
    LaunchedEffect(manager) {
        var pending = false
        snapshotFlow { actions.enginePromptPending }.collect { showing ->
            if (pending && !showing) manager.revision++
            pending = showing
        }
    }
    LaunchedEffect(manager, manager.revision) {
        // A permission change can reload the extension. Keep the last complete
        // snapshot while the two registry reads refer to different versions.
        if (manager.busy) delay(240)
        val snapshot = actions.inventory()
        if (snapshot != null) manager.inventory = snapshot
        if (snapshot == null || snapshot.items.isEmpty() || manager.busy) {
            delay(650)
            manager.inventory = actions.inventory() ?: snapshot
        }
        manager.busy = false
        if (manager.inventory == null) manager.error = "暂时无法读取扩展"
    }
    return manager
}

@Composable
internal fun ExtensionNote(message: String) {
    Text(message, Modifier.padding(horizontal = 14.dp), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ManagerError(manager: ExtensionManager) {
    manager.error?.let { message ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(message, Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
            TextButton({ manager.error = null; manager.revision++ }) { Text("重试") }
        }
    }
}

@Composable
internal fun PrivateExtensionGroup(manager: ExtensionManager) {
    SettingsGroup("扩展") { PrivateDefault(manager) }
    ManagerError(manager)
}

@Composable
internal fun PrivateDefault(manager: ExtensionManager) {
    val registry = manager.inventory
    SettingsToggle("无痕模式默认启用扩展", "单独设置过的扩展不受影响",
        registry?.privateEnabled == true, registry != null && !manager.busy) { allow ->
        manager.perform { manager.actions.allowPrivateExtensions(allow) }
    }
}

private data class Recommendation(val name: String, val description: String, val slug: String,
    val tint: Color, val glyph: Int, val edge: String) {
    val id get() = slug.substringAfterLast('/')
    val url get() = "https://chromewebstore.google.com/detail/$slug?hl=zh-CN"
    val edgeUrl get() = "https://microsoftedge.microsoft.com/addons/detail/$edge"
    val edgeId get() = edge.substringAfterLast('/')
}

private val recommendations = listOf(
    Recommendation("uBlock Origin Lite", "按规则拦截广告和跟踪器",
        "ublock-origin-lite/ddkjiahejlhfcafbddmgiahcphecmpfh", Color(0xFFBD4546), R.drawable.ic_private_view,
        "ublock-origin-lite/cimighlppcgcoapaliogpjjdehbnofhn"),
    Recommendation("沉浸式翻译", "双语对照，原文会发给翻译服务",
        "immersive-translate-ai-we/bpoadfkcbjbfhfodiogcnhhhpibjhbnh", Color(0xFFCE488A), R.drawable.ic_page,
        "immersive-translate-ai-w/amkbmndfnliijdhojkpoglbnaaahippg"),
    Recommendation("Dark Reader", "为不同网站调节亮度与对比度",
        "dark-reader/eimadpbcbfnmbkopoojfekhnkhdbieeh", Color(0xFF444778), R.drawable.ic_display,
        "dark-reader/ifoakfbpdcdoeenechcleahebpibofpc"),
    Recommendation("SponsorBlock", "跳过社区标记的视频赞助片段",
        "sponsorblock-for-youtube/mnjggcdmjocbbbhaepdhchncahnbgone", Color(0xFF098775), R.drawable.ic_playback,
        "sponsorblock-for-youtube-/mbmgnelfcpoecdepckhlhegpcehmpmji"),
)

@Composable
internal fun ExtensionSuggestions(manager: ExtensionManager, open: (String) -> Unit) {
    val installed = manager.inventory?.items?.map { it.item.id }.orEmpty()
    var choice by remember { mutableStateOf<Recommendation?>(null) }
    choice?.let { extension ->
        BrowserDialog(onDismissRequest = { choice = null }, title = { Text(extension.name) },
            text = { Column {
                SettingLink("Microsoft Edge 加载项", "在网页底部点安装", R.drawable.ic_globe) {
                    choice = null
                    open(extension.edgeUrl)
                }
                SettingLink("Chrome 网上应用店", "在商店页点添加至 Chrome", R.drawable.ic_globe) {
                    choice = null
                    open(extension.url)
                }
            } }, confirmButton = { TextButton({ choice = null }) { Text("取消") } })
    }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        recommendations.forEachIndexed { index, item ->
            val exists = item.id in installed || item.edgeId in installed
            val radius = 23.dp
            val shape = RoundedCornerShape(
                if (index == 0) radius else 6.dp, if (index == 0) radius else 6.dp,
                if (index == recommendations.lastIndex) radius else 6.dp,
                if (index == recommendations.lastIndex) radius else 6.dp)
            Row(Modifier.fillMaxWidth().clip(shape).background(colors.surfaceContainerLowest.copy(alpha = .92f))
                .clickable(role = Role.Button, onClickLabel = "在商店中查看") {
                    when {
                        item.id in installed -> open(item.url)
                        item.edgeId in installed -> open(item.edgeUrl)
                        else -> choice = item
                    }
                }
                .padding(horizontal = 14.dp, vertical = 17.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(42.dp).background(Brush.linearGradient(listOf(
                    androidx.compose.ui.graphics.lerp(item.tint, Color.White, .23f), item.tint)),
                    RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
                    when (item.glyph) {
                        R.drawable.ic_page -> Text("译", style = MaterialTheme.typography.titleLarge,
                            color = Color.White, fontWeight = FontWeight.Medium)
                        R.drawable.ic_display -> Canvas(Modifier.size(24.dp)) {
                            drawCircle(Color(0xFFFFDF94))
                            drawCircle(item.tint, size.width * .42f, center + Offset(size.width * .18f, -size.height * .18f))
                        }
                        else -> Icon(painterResource(item.glyph), null, Modifier.size(25.dp), tint = Color.White)
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                    Text(item.description, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                Text(if (exists) "已添加" else "＋ 添加", Modifier.background(
                    colors.primary.copy(alpha = .1f), CircleShape).padding(horizontal = 12.dp, vertical = 8.dp),
                    color = colors.primary, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

private data class ExtensionRoute(val id: String) : NavKey

@Composable
internal fun ExtensionCenter(actions: BrowserActions, back: (() -> Unit)?, close: () -> Unit,
    target: String?, select: (String?) -> Unit, direct: Boolean, updates: () -> Unit) {
    val manager = rememberExtensionManager(actions)
    val registry = manager.inventory
    val selected = registry?.items?.find { it.item.id == target }
    fun open(url: String) {
        if (actions.visitExtension(url)) close() else manager.error = "无法打开此页面"
    }
    var discover by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val mine = rememberScrollState()
    val storeScroll = rememberScrollState()
    LaunchedEffect(registry, target, manager.busy) {
        if (registry != null && target != null && selected == null && !manager.busy) select(null)
    }
    SettingsStack(selected?.let { ExtensionRoute(it.item.id) }, onBack = { select(null) }, index = {
        SettingsPageFrame("扩展管理", if (direct) "返回浏览器" else "返回设置", back, scrollState = if (discover) storeScroll else mine,
            glassEnabled = actions.options[Option.DOCK_BLUR]) {
            ExtensionColumn {
                val colors = MaterialTheme.colorScheme
                SettingsTabs(listOf("我的扩展", "发现"), if (discover) 1 else 0) { discover = it == 1 }
                ManagerError(manager)
                SettingsGroup("") { LocalExtensionLink(manager) }
                if (discover) {
                    ExtensionSuggestions(manager, ::open)
                    SettingsGroup("扩展商店") {
                        ExtensionCatalog.entries.forEach { store ->
                            SettingLink(store.label, "", R.drawable.ic_extensions) { open(store.url) }
                        }
                    }
                } else {
                    if (registry == null && manager.error == null) {
                        silverpoetry.rainium.design.BrowserProgress(Modifier.fillMaxWidth())
                    } else if (registry != null) {
                        if (registry.items.size >= 5 || query.isNotEmpty()) {
                            silverpoetry.rainium.design.BrowserField(value = query, onValueChange = { query = it },
                                modifier = Modifier.fillMaxWidth(), singleLine = true, label = "搜索已安装的扩展")
                        }
                        val shown = registry.items.filter { it.item.name.contains(query.trim(), ignoreCase = true) }
                        if (shown.isEmpty()) {
                            Column(Modifier.fillMaxWidth().padding(vertical = 18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(painterResource(R.drawable.ic_extensions), null, Modifier.size(48.dp), colors.primary)
                                Text(if (query.isBlank()) "还没有扩展" else "没有匹配的扩展",
                                    Modifier.padding(12.dp), style = MaterialTheme.typography.titleMedium)
                                TextButton({ if (query.isNotBlank()) query = "" else discover = true }) {
                                    Text(if (query.isNotBlank()) "显示全部" else "发现扩展")
                                }
                            }
                        } else {
                            SettingsGroup("已安装 ${registry.items.size}  ·  已启用 ${registry.items.count { it.enabled }}") {
                                shown.forEach { entry ->
                                    key(entry.item.id) {
                                        ExtensionIdentity(manager, entry, details = { select(entry.item.id) }) {
                                            Box(Modifier.semantics { contentDescription = "启用" + entry.item.name }) {
                                                silverpoetry.rainium.design.BrowserSwitch(entry.enabled,
                                                    if (entry.canChange && !manager.busy) ({ enable ->
                                                        manager.perform { actions.changeExtension(entry.item,
                                                            if (enable) ExtensionChange.ENABLE else ExtensionChange.DISABLE) }
                                                    }) else null)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    SettingsGroup("管理") {
                        SettingLink("检查扩展更新", "", R.drawable.ic_refresh, action = updates)
                        SettingLink("扩展开发工具", "加载扩展时，选能看到 manifest.json 的文件夹", R.drawable.ic_tune) {
                            if (actions.extensionTools()) close() else manager.error = "无法打开扩展开发工具"
                        }
                    }
                }
            }
        }
    }) { route ->
        val entry = registry?.items?.find { it.item.id == route.id }
        SettingsPageFrame("扩展详情", "扩展管理", { select(null) }, scrollState = rememberScrollState(),
            glassEnabled = actions.options[Option.DOCK_BLUR]) {
            if (entry != null) ExtensionColumn {
                ExtensionProfile(manager, entry, updates, ::open, close) { select(null) }
            }
        }
    }
}

@Composable
private fun ColumnScope.ExtensionColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 720.dp).fillMaxWidth()
        .padding(horizontal = preferenceGutter, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
}

@Composable
internal fun ExtensionIdentity(manager: ExtensionManager, entry: ManagedExtension, details: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null) {
    val item = entry.item
    val colors = MaterialTheme.colorScheme
    val shortcut = manager.actions.shortcutFor(item.id)
    val source = entry.sourceLabel
    Row(Modifier.fillMaxWidth().then(if (details != null) Modifier.clickable(role = Role.Button, onClick = details)
        else Modifier).padding(16.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        if (shortcut != null) Box(Modifier.size(if (details != null) 42.dp else 62.dp), contentAlignment = Alignment.Center) { ExtensionIcon(manager.actions, shortcut, if (details != null) 36.dp else 49.dp) }
        else Box(Modifier.size(if (details != null) 42.dp else 62.dp).background(colors.secondaryContainer, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center) {
            Text(item.name.take(1), style = MaterialTheme.typography.titleLarge, color = colors.onSecondaryContainer)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            Text(if (details == null) "v${item.version}  ·  ${entry.author.ifBlank { source }}"
                else if (entry.enabled) "$source  ·  " + entry.access.title else "$source  ·  ${entry.stoppedLabel}",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        trailing?.invoke()
        if (details != null) {
            Icon(painterResource(Icons.drawable.ic_arrow), null, Modifier.size(16.dp), tint = colors.outline)
        }
    }
}

private val ManagedExtension.access get() = AccessScope.of(effectiveApis, hosts + scripts)

@Composable
private fun ExtensionProfile(manager: ExtensionManager, entry: ManagedExtension, updates: () -> Unit,
    open: (String) -> Unit, close: () -> Unit, removed: () -> Unit) {
    val item = entry.item
    val actions = manager.actions
    val colors = MaterialTheme.colorScheme
    val scope = entry.access
    var confirm by remember { mutableStateOf(false) }
    var choose by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(colors.surfaceContainerLowest)
        .background(Brush.linearGradient(listOf(colors.primary.copy(alpha = .14f),
            colors.tertiary.copy(alpha = .07f), colors.primary.copy(alpha = .035f)))).padding(8.dp)) {
        ExtensionIdentity(manager, entry)
        if (entry.description.isNotBlank()) Text(entry.description,
            Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(21.dp)).background(colors.surfaceContainerLowest.copy(alpha = .74f))) {
            SettingsToggle(if (entry.enabled) "已启用" else "已停用", null, entry.enabled,
                entry.canChange && !manager.busy) { enable ->
                manager.perform { actions.changeExtension(item, if (enable) ExtensionChange.ENABLE else ExtensionChange.DISABLE) }
            }
        }
    }
    ManagerError(manager)
    ExtensionRecovery(manager, entry, updates, close)
    ExtensionGrants(manager, entry)
    SettingsGroup("可访问的内容") {
        Column(Modifier.padding(horizontal = 17.dp, vertical = 13.dp)) {
            AccessMeter(scope)
            Text(when {
                !entry.enabled -> "扩展已停用，以下权限在启用后生效。"
                scope == AccessScope.BROAD -> "请确认你信任此扩展的开发者。"
                scope == AccessScope.SENSITIVE -> "可使用以下功能和数据。"
                entry.effectiveApis.isEmpty() -> "未授予额外权限。"
                else -> "可以使用以下浏览器功能。"
            }, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        val sites = entry.hosts + entry.scripts
        if (sites.isNotEmpty()) {
            val text = when {
                "<all_urls>" in sites -> if (entry.fileAccess == false) "访问所有网站，不包括本地文件" else "访问所有支持的网址"
                "*://*/*" in sites || ("http://*/*" in sites && "https://*/*" in sites) -> "访问所有 HTTP 和 HTTPS 网站"
                sites.size == 1 -> siteLabel(sites.first())
                else -> "可访问 ${sites.size} 组网站"
            }
            AccessLine(text, "sites", AccessScope.of(emptyList(), sites), Modifier.padding(horizontal = 17.dp))
        }
        var expanded by remember { mutableStateOf(false) }
        val sorted = remember(entry.effectiveApis) { entry.effectiveApis.sortedByDescending { AccessScope.of(listOf(it), emptyList()) } }
        for (api in if (expanded) sorted else sorted.take(5)) {
            AccessLine(permissionSummary(api), api, AccessScope.of(listOf(api), emptyList()), Modifier.padding(horizontal = 17.dp))
        }
        if (sorted.size > 5) TextButton({ expanded = !expanded }, Modifier.fillMaxWidth()) {
            Text(if (expanded) "收起" else "全部 ${sorted.size} 项权限")
        }
        Spacer(Modifier.height(6.dp))
    }
    val defaultText = "跟随默认（" + (if (manager.inventory?.privateEnabled == true) "允许" else "禁止") + "）"
    val choices = listOf(defaultText, "始终允许", "始终禁止")
    SettingsGroup("使用方式") {
        SettingLink("在无痕标签页中运行", when {
            !item.supported -> "此扩展不支持无痕模式"
            !entry.enabled && !entry.canAllowPrivate -> "请先启用此扩展"
            else -> choices[entry.privateChoice.ordinal]
        },
            R.drawable.ic_private, enabled = entry.canAllowPrivate && !manager.busy) { choose = true }
        if (entry.hasOptions) SettingLink("扩展设置", "", R.drawable.ic_tune, enabled = entry.enabled) {
            if (actions.changeExtension(item, ExtensionChange.OPTIONS)) close() else manager.error = "无法打开扩展设置"
        }
    }
    if (choose) BrowserDialog(onDismissRequest = { choose = false }, title = { Text("在无痕标签页中运行") },
        text = {
            Column {
                Text("允许后，${item.name} 也能访问无痕网页。",
                    style = MaterialTheme.typography.bodyMedium)
                PrivateChoice.entries.forEach { choice ->
                    val checked = choice == entry.privateChoice
                    Row(Modifier.fillMaxWidth().selectable(checked, role = Role.RadioButton) {
                        choose = false
                        if (!checked) when (choice) {
                            PrivateChoice.DEFAULT -> manager.perform { actions.changeExtension(item, ExtensionChange.INHERIT) }
                            else -> manager.grant(entry, choice == PrivateChoice.ALLOW)
                        }
                    }.heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(checked, null)
                        Text(choices[choice.ordinal], Modifier.padding(start = 14.dp))
                    }
                }
            }
        }, confirmButton = { Action(onClick = { choose = false }) { Text("取消") } })
    SettingsGroup("关于") {
        SettingLink("安装来源", entry.sourceLabel, R.drawable.ic_info, enabled = false, arrow = false) {}
        val listing = when (entry.origin) {
            "chrome" -> "https://chromewebstore.google.com/detail/" + item.id
            "edge" -> "https://microsoftedge.microsoft.com/addons/detail/" + item.id
            else -> null
        }
        if (listing != null) {
            SettingLink("检查扩展更新", "当前版本 " + item.version, R.drawable.ic_refresh, action = updates)
            SettingLink("更新来源", if (entry.origin == "chrome") "Chrome 网上应用店" else "Microsoft Edge 加载项",
                R.drawable.ic_open_in_new) { open(listing) }
        }
        val homepage = remember(entry.homepage) { runCatching { java.net.URI(entry.homepage) }.getOrNull()
            ?.takeIf { it.scheme == "https" && it.host != null && it.userInfo == null } }
        if (homepage != null) SettingLink("开发者主页", homepage.host, R.drawable.ic_globe) { open(entry.homepage) }
        var identifiers by remember { mutableStateOf(false) }
        SettingLink("权限明细与扩展 ID", if (identifiers) "收起" else "", R.drawable.ic_info) { identifiers = !identifiers }
        if (identifiers) {
            androidx.compose.foundation.text.selection.SelectionContainer {
                Column(Modifier.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ExtensionNote("ID  ${item.id}")
                    ExtensionNote("版本  ${item.version}")
                    if (entry.active.isNotEmpty()) ExtensionNote(entry.active.sorted().joinToString(" · "))
                }
            }
            PermissionGroup("必需权限", entry.required)
            PermissionGroup("已授予的可选权限", entry.grantedOptional)
            PermissionGroup("未授予的可选权限", entry.ungrantedOptional)
            PermissionGroup("其他有效权限", entry.active - entry.required - entry.optional)
            PermissionGroup("已授权的网站", entry.hosts, sites = true)
            PermissionGroup("内容脚本匹配范围", entry.scripts, sites = true)
            PermissionGroup("已限制的网站", entry.withheld + entry.restrictedFiles, sites = true)
            PermissionGroup("声明的必要网站", entry.requiredHosts - entry.hosts - entry.withheld, sites = true)
            PermissionGroup("声明的可选网站", entry.optionalHosts - entry.hosts - entry.withheld, sites = true)
        }
    }
    if (entry.canRemove) {
        TextButton({ confirm = true }, Modifier.fillMaxWidth(), enabled = !manager.busy) {
            Text("移除扩展", color = MaterialTheme.colorScheme.error)
        }
    }
    if (confirm) BrowserDialog(onDismissRequest = { confirm = false },
        title = { Text("移除“${item.name}”？") }, text = { Text("同时删除此扩展在本机保存的数据。") },
        dismissButton = { TextButton({ confirm = false }) { Text("取消") } },
        confirmButton = { TextButton({
            confirm = false
            manager.perform { manager.actions.changeExtension(item, ExtensionChange.REMOVE).also { if (it) removed() } }
        }) { Text("移除", color = MaterialTheme.colorScheme.error) } })
}

@Composable
private fun PermissionGroup(title: String, values: Set<String>, sites: Boolean = false) {
    if (values.isEmpty()) return
    var expanded by remember(values) { mutableStateOf(false) }
    val sorted = remember(values) { values.sorted() }
    SettingsGroup("$title · ${values.size}") {
        for (value in if (expanded) sorted else sorted.take(5)) {
            Text(if (sites) siteLabel(value) else permissionSummary(value),
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                style = MaterialTheme.typography.bodyMedium)
        }
        if (values.size > 5) TextButton({ expanded = !expanded }, Modifier.fillMaxWidth()) {
            Text(if (expanded) "收起" else "查看全部")
        }
    }
}
