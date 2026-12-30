package silverpoetry.rainium.window

import top.yukonga.miuix.kmp.nav.core.NavKey
import androidx.compose.foundation.background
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
internal fun PrivateExtensionGroup(manager: ExtensionManager, individual: Boolean = true) {
    val registry = manager.inventory
    val enabled = registry?.privateEnabled == true
    SettingsGroup("无痕浏览") {
        SettingsToggle("允许使用扩展", if (enabled) "仅运行已单独允许的扩展" else "所有扩展均停用并隐藏",
            enabled, registry != null && !manager.busy) { allow ->
            manager.perform { manager.actions.allowPrivateExtensions(allow) }
        }
        if (individual && enabled) registry.items.forEach { entry ->
            key(entry.item.id) { PrivateGrant(manager, entry, entry.item.name) }
        }
    }
    if (enabled) ExtensionNote("允许的扩展可能读取和保存无痕网页内容。更改后请刷新已打开的网页。")
    ManagerError(manager)
}

@Composable
private fun PrivateGrant(manager: ExtensionManager, entry: ManagedExtension, label: String) {
    val allowed = manager.inventory?.privateEnabled == true
    val note = when {
        !entry.item.supported -> "此扩展不支持无痕浏览"
        !allowed -> "请先在扩展管理中允许无痕使用"
        !entry.enabled -> "扩展已停用"
        else -> null
    }
    SettingsToggle(label, note, allowed && entry.enabled && entry.item.allowed, allowed && entry.canAllowPrivate && !manager.busy) {
        manager.grant(entry, it)
    }
}

private data class Recommendation(val name: String, val description: String, val slug: String,
    val translation: Boolean = false) {
    val id get() = slug.substringAfterLast('/')
    val url get() = "https://chromewebstore.google.com/detail/$slug?hl=zh-CN"
}

private val recommendations = listOf(
    Recommendation("沉浸式翻译", "双语对照，原文将发送给所选翻译服务",
        "immersive-translate-ai-we/bpoadfkcbjbfhfodiogcnhhhpibjhbnh", translation = true),
    Recommendation("Dark Reader", "为网站自定义亮度、对比度和配色",
        "dark-reader/eimadpbcbfnmbkopoojfekhnkhdbieeh"),
)

@Composable
internal fun ExtensionSuggestions(manager: ExtensionManager, open: (String) -> Unit) {
    val installed = manager.inventory?.items?.map { it.item.id } ?: return
    val available = recommendations.filterNot { it.id in installed }
    if (available.isEmpty()) return
    SettingsGroup("推荐扩展") {
        for (item in available) {
            val colors = MaterialTheme.colorScheme
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "在商店中查看") { open(item.url) }
                .padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                val tint = if (item.translation) Color(0xFFD04C87) else Color(0xFF41477B)
                Box(Modifier.size(38.dp).background(tint, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    if (item.translation) Text("译", style = MaterialTheme.typography.titleLarge,
                        color = Color.White, fontWeight = FontWeight.Medium)
                    else Canvas(Modifier.size(23.dp)) {
                        drawCircle(Color(0xFFFFDF94))
                        drawCircle(tint, size.width * .42f, center + Offset(size.width * .18f, -size.height * .18f))
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(item.name, style = MaterialTheme.typography.titleMedium)
                    Text(item.description, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                Text("查看", color = colors.primary, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

private data class ExtensionRoute(val id: String) : NavKey

@Composable
internal fun ExtensionCenter(actions: BrowserActions, back: (() -> Unit)?, close: () -> Unit,
    target: String?, select: (String?) -> Unit, updates: () -> Unit) {
    val manager = rememberExtensionManager(actions)
    val registry = manager.inventory
    val selected = registry?.items?.find { it.item.id == target }
    fun open(url: String) {
        if (actions.visitExtension(url)) close() else manager.error = "无法打开扩展商店"
    }
    val listScroll = rememberScrollState()
    LaunchedEffect(registry, target, manager.busy) {
        if (registry != null && target != null && selected == null && !manager.busy) select(null)
    }
    SettingsStack(selected?.let { ExtensionRoute(it.item.id) }, onBack = { select(null) }, index = {
        SettingsPageFrame("扩展管理", "返回设置", back, scrollState = listScroll,
            glassEnabled = actions.options[Option.DOCK_BLUR]) {
            ExtensionColumn {
                if (registry != null) {
                    val count = registry.items.count { it.enabled }
                    SettingsGroup("已安装 ${registry.items.size}  ·  已启用 $count") {
                        if (registry.items.isEmpty()) Text("尚未安装扩展", Modifier.padding(18.dp))
                        registry.items.forEach { entry ->
                            key(entry.item.id) {
                                ExtensionIdentity(manager, entry, details = { select(entry.item.id) })
                            }
                        }
                    }
                }
                PrivateExtensionGroup(manager, individual = false)
                SettingsGroup("获取扩展") {
                    ExtensionCatalog.entries.forEach { store ->
                        SettingLink(store.label, "", R.drawable.ic_extensions) { open(store.url) }
                    }
                    SettingLink("检查扩展更新", "", R.drawable.ic_refresh, action = updates)
                }
                ExtensionSuggestions(manager, ::open)
                SettingsGroup("开发者") {
                    SettingLink("扩展开发工具", "加载已解压的扩展、检查后台服务", R.drawable.ic_tune) {
                        if (actions.extensionTools()) close() else manager.error = "无法打开扩展开发工具"
                    }
                }
            }
        }
    }) { route ->
        val entry = registry?.items?.find { it.item.id == route.id }
        SettingsPageFrame("扩展详情", "扩展管理", { select(null) }, scrollState = rememberScrollState(),
            glassEnabled = actions.options[Option.DOCK_BLUR]) {
            if (entry != null) ExtensionColumn { ExtensionProfile(manager, entry) { select(null) } }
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
    val source = when (entry.origin) {
        "chrome" -> "Chrome 网上应用店"
        "edge" -> "Microsoft Edge"
        "bundled" -> "随浏览器提供"
        else -> "本地安装"
    }
    Row(Modifier.fillMaxWidth().then(if (details != null) Modifier.clickable(role = Role.Button, onClick = details)
        else Modifier).padding(16.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        if (shortcut != null) Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) { ExtensionIcon(manager.actions, shortcut, 30.dp) }
        else Box(Modifier.size(38.dp).background(colors.secondaryContainer, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center) {
            Text(item.name.take(1), style = MaterialTheme.typography.titleLarge, color = colors.onSecondaryContainer)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            Text("$source · ${item.version}", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        trailing?.invoke()
        if (details != null) {
            Text(if (entry.enabled) "已启用" else "已停用",
                color = if (entry.enabled) colors.primary else colors.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge)
            Icon(painterResource(Icons.drawable.ic_arrow), null, Modifier.size(16.dp), tint = colors.outline)
        }
    }
}

@Composable
private fun ExtensionProfile(manager: ExtensionManager, entry: ManagedExtension, removed: () -> Unit) {
    val item = entry.item
    var confirm by remember { mutableStateOf(false) }
    SettingsGroup("常规") {
        ExtensionIdentity(manager, entry)
        SettingsToggle("启用", null, entry.enabled, entry.canChange && !manager.busy) { enable ->
            manager.perform {
                manager.actions.changeExtension(item, if (enable) ExtensionChange.ENABLE else ExtensionChange.DISABLE)
            }
        }
        PrivateGrant(manager, entry, "允许在无痕模式下运行")
    }
    ManagerError(manager)
    PermissionGroup("必需权限", entry.required)
    PermissionGroup("已授予的可选权限", entry.grantedOptional)
    PermissionGroup("未授予的可选权限", entry.ungrantedOptional)
    PermissionGroup("其他有效权限", entry.active - entry.required - entry.optional)
    PermissionGroup("已授权的网站", entry.hosts, sites = true)
    PermissionGroup("内容脚本匹配范围", entry.scripts, sites = true)
    PermissionGroup("已限制的网站", entry.withheld, sites = true)
    PermissionGroup("声明的必要网站", entry.requiredHosts - entry.hosts - entry.withheld, sites = true)
    PermissionGroup("声明的可选网站", entry.optionalHosts - entry.hosts - entry.withheld, sites = true)
    if (entry.active.isEmpty() && entry.hosts.isEmpty() && entry.scripts.isEmpty()) ExtensionNote("未获得额外权限")
    var identifiers by remember { mutableStateOf(false) }
    TextButton({ identifiers = !identifiers }) {
        Text(if (identifiers) "收起技术信息" else "查看技术信息")
    }
    if (identifiers) {
        androidx.compose.foundation.text.selection.SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ExtensionNote("ID  ${item.id}")
                if (entry.active.isNotEmpty()) ExtensionNote(entry.active.sorted().joinToString(" · "))
            }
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
