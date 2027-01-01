package silverpoetry.rainium.window

import silverpoetry.rainium.design.BrowserSheet
import silverpoetry.rainium.design.ActionStyle
import silverpoetry.rainium.design.BrowserButton
import silverpoetry.rainium.design.BrowserSearchField
import silverpoetry.rainium.design.BrowserDialog
import kotlinx.coroutines.launch
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventDispatcherOwner
import androidx.compose.animation.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.DpSize
import silverpoetry.rainium.browser.WindowLayout
import silverpoetry.rainium.design.LocalMiuix
import silverpoetry.rainium.design.MiuixLink
import silverpoetry.rainium.design.PreferenceScaffold
import silverpoetry.rainium.design.PreferenceBarButton
import silverpoetry.rainium.design.preferenceGutter
import silverpoetry.rainium.design.browserVerticalScroll
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.material.icons.Icons as MaterialIcons
import androidx.compose.material.icons.outlined.Info
import silverpoetry.rainium.browser.BrowserCommand
import silverpoetry.rainium.browser.Toolbar
import silverpoetry.rainium.browser.ToolbarKind
import silverpoetry.rainium.design.R as Icons
import silverpoetry.rainium.feature.search.SearchModel
import silverpoetry.rainium.search.SearchCatalog
import silverpoetry.rainium.search.SearchScope
import silverpoetry.rainium.feature.search.ChooseEngine
import silverpoetry.rainium.feature.search.SearchIcons

/** Stays in the browser activity so returning from a category never recreates the webpage. */
@Composable
internal fun SettingsScreen(actions: BrowserActions, catalog: SearchCatalog?, bars: Map<ToolbarKind, Toolbar>,
    window: WindowLayout, frame: DpSize, hasBars: Boolean, writing: Boolean, error: String?, save: (Toolbar) -> Unit,
    edit: (Toolbar, ToolbarSection) -> Unit, close: () -> Unit,
    guide: () -> Unit, searchModel: SearchModel?, active: Boolean = true) {
    // A menu shortcut owns its own root. Resolve it before the very first frame
    // so the window slide never also pushes a category over the settings index.
    var root by rememberSaveable { mutableStateOf(when {
        actions.showExtensionSettings && actions.regularPage -> SettingPage.EXTENSIONS
        actions.showUpdates -> SettingPage.UPDATES
        else -> null
    }) }
    var selected by rememberSaveable { mutableStateOf<SettingPage?>(null) }
    var extensionId by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(actions.showExtensionSettings, actions.showUpdates) {
        if (actions.showExtensionSettings || actions.showUpdates) {
            root = if (actions.showExtensionSettings && actions.regularPage) SettingPage.EXTENSIONS
                else if (actions.showUpdates) SettingPage.UPDATES else null
            selected = null
            extensionId = null
            actions.showExtensionSettings = false
            actions.showUpdates = false
        }
    }
    var query by rememberSaveable { mutableStateOf("") }
    var dataPage by rememberSaveable { mutableStateOf<DataPage?>(null) }
    LaunchedEffect(actions.showPrivateSettings) {
        if (actions.showPrivateSettings) {
            query = ""
            selected = SettingPage.DATA
            dataPage = DataPage.PRIVATE
            actions.showPrivateSettings = false
        }
    }
    val focus = LocalFocusManager.current
    val screens = remember(query, hasBars, window.tablet, actions.regularPage) {
        settingGroups.flatten().filter { (hasBars || it != SettingPage.BARS) &&
            (actions.regularPage || (it != SettingPage.EXTENSIONS && it != SettingPage.GUIDE)) &&
            it.matches(query, window.tablet) }
    }
    val matchingInfo = query.isNotBlank() && "关于与诊断 内核版本 Chromium 版本 崩溃 闪退 Rainium".contains(query.trim(), ignoreCase = true)
    fun about() {
        focus.clearFocus()
        actions.run(BrowserCommand.DIAGNOSTICS)
    }
    val menuScroll = rememberScrollState()
    val requester = remember { FocusRequester() }
    LaunchedEffect(active) {
        if (active) requester.requestFocus() else focus.clearFocus()
    }
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val direction = LocalLayoutDirection.current
    val density = LocalDensity.current
    val width = with(density) {
        frame.width - (insets.getLeft(this, direction) + insets.getRight(this, direction)).toDp()
    }
    val height = with(density) {
        frame.height - (insets.getTop(this) + insets.getBottom(this)).toDp()
    }
    // Touch layout is independent of the width available to the category list.
    val split = root == null && width >= 640.dp * density.fontScale.coerceIn(1f, 1.32f) && height >= 400.dp
    val destination = selected ?: root ?: if (split) screens.firstOrNull { it != SettingPage.GUIDE } else null
    fun back() {
        when {
            writing -> Unit
            destination == SettingPage.EXTENSIONS && extensionId != null -> extensionId = null
            destination == SettingPage.DATA && dataPage != null -> dataPage = null
            !split && selected != null -> selected = null
            query.isNotEmpty() -> { query = ""; focus.clearFocus() }
            else -> close()
        }
    }
    // Hardware, gesture completion and the toolbar all use the same one-level pop.
    BackHandler(enabled = active) { back() }
    val index: @Composable () -> Unit = {
        SettingsIndex(query, screens, matchingInfo, split, destination.takeIf { split }, menuScroll,
            catalog?.selected(SearchScope.GLOBAL)?.name, active, actions.options[Option.DOCK_BLUR],
            onQuery = { query = it.take(64); selected = null; dataPage = null; extensionId = null },
            back = ::back, about = ::about,
            open = { page ->
                focus.clearFocus()
                if (page == SettingPage.GUIDE) guide() else { dataPage = null; extensionId = null; selected = page }
            })
    }
    val detail: @Composable (SettingPage) -> Unit = { page ->
        if (page == SettingPage.EXTENSIONS) {
            ExtensionCenter(actions, if (split) null else ::back, close, extensionId, { extensionId = it }, direct = root != null,
                updates = { query = ""; selected = SettingPage.UPDATES })
        } else if (page == SettingPage.LICENSES) {
            LicensePage(actions, if (split) null else ::back, close)
        } else if (page == SettingPage.UPDATES) {
            val updates = actions.updates
            val scope = rememberCoroutineScope()
            SettingsPageFrame(page.title, "返回设置", if (split) null else ::back,
                scrollState = rememberScrollState(), glassEnabled = actions.options[Option.DOCK_BLUR]) {
                Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = preferenceGutter)
                    .padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    SettingsGroup("Rainium · " + silverpoetry.rainium.browser.RainiumRelease.DISPLAY) {
                        SettingsToggle("自动检查更新", "普通浏览时每天向 GitHub 查询版本，安装前由你确认",
                            updates.automatic, change = updates::enable)
                        SettingLink("立即检查", updates.status, R.drawable.ic_refresh) {
                            scope.launch { updates.check(manual = true) }
                        }
                        val tag = updates.upgrade
                        SettingLink(if (tag == null) "查看发布记录" else "查看新版本",
                            tag ?: "GitHub Releases", R.drawable.ic_page) {
                            if (actions.releasePage(tag)) close()
                        }
                    }
                    val store = actions.storeUpdates
                    val regular = actions.regularPage
                    SettingsGroup("已安装扩展") {
                        SettingsToggle("自动检查扩展更新", "每天向对应商店查询扩展 ID 和版本，不会自动安装",
                            store.automatic, change = store::enable)
                        SettingLink("检查扩展更新", if (regular) store.status else "请切换到普通标签",
                            R.drawable.ic_extensions) {
                            if (regular) scope.launch { store.check(manual = true) }
                        }
                    }
                    if (regular && store.available.isNotEmpty()) {
                        var confirm by remember { mutableStateOf<silverpoetry.rainium.browser.StoreVersion?>(null) }
                        SettingsGroup("可用更新") {
                            store.available.forEach { (item, next) ->
                                SettingLink(item.name, "${item.version} → $next", R.drawable.ic_extensions) {
                                    if (!store.checking && store.installing == null) confirm = item
                                }
                            }
                        }
                        confirm?.let { item ->
                            val source = if (item.store == "edge") "Edge 加载项" else "Chrome 应用商店"
                            BrowserDialog(onDismissRequest = { confirm = null }, title = { Text("更新扩展？") },
                                text = { Text("${item.name}\n$source · ${item.version} → ${store.available[item]}\n${item.id}") },
                                dismissButton = { Action({ confirm = null }) { Text("取消") } },
                                confirmButton = { Action(onClick = {
                                    confirm = null
                                    scope.launch { store.install(item) }
                                }, closeOnClick = true) { Text("更新") } })
                        }
                    }
                    Text("纸间随 Rainium 一起更新。本地加载且没有商店更新地址的扩展需要手动更新。",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else SettingsCategory(page, dataPage, { dataPage = it }, if (split) null else ::back,
            actions, searchModel, window, bars[window.kind], writing, error, save, edit)
    }
    val body: @Composable () -> Unit = {
        val direct = root
        if (direct == null) SettingsLayout(active, requester, ::back, insets, split, width, destination, index, detail)
        else SettingsLayout(active, requester, ::back, insets, false, width, selected, { detail(direct) }, detail)
    }
    val owner = LocalNavigationEventDispatcherOwner.current
    if (LocalMiuix.current && owner != null) {
        // NavDisplay installs a predictive handler for every non-root stack.
        // Keep its normal route transitions, but never feed it gesture progress.
        val scope = rememberNavigationEventDispatcherOwner(false, owner)
        CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides scope, content = body)
    } else body()
}

@Composable
private fun SettingsLayout(
    active: Boolean, requester: FocusRequester, back: () -> Unit, insets: WindowInsets,
    split: Boolean, width: androidx.compose.ui.unit.Dp, destination: SettingPage?,
    index: @Composable () -> Unit, detail: @Composable (SettingPage) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxSize().then(if (active) Modifier.semantics { paneTitle = "浏览器设置" }
        else Modifier.clearAndSetSemantics {}), color = colors.surfaceContainerLow) {
        // Keep the route stack at window size, including its dimmer and exit layers.
        // Each scaffold reserves the safe area inside the moving page.
        val content = Modifier.fillMaxSize()
            .focusProperties { canFocus = active }.focusRequester(requester).onPreviewKeyEvent {
                if (!active || it.key != Key.Escape) false else {
                    if (it.type == KeyEventType.KeyUp) back()
                    true
                }
            }.focusable(enabled = active)
        if (split) {
            // Search and category selection should never replace the left-hand pane.
            Row(content.windowInsetsPadding(insets.only(WindowInsetsSides.Horizontal))) {
                Box(Modifier.width((width * .4f).coerceIn(272.dp, 358.dp)).fillMaxHeight()) { index() }
                VerticalDivider(Modifier.fillMaxHeight(), color = colors.outlineVariant.copy(alpha = .45f))
                AnimatedContent(destination, modifier = Modifier.weight(1f).fillMaxHeight().clipToBounds(),
                    transitionSpec = {
                        (fadeIn(BrowserMotion.step()) togetherWith fadeOut(BrowserMotion.step())).using(null)
                    }, label = "Settings category"
                ) { current ->
                    if (current != null) {
                        val leaving = current != destination
                        Box(Modifier.fillMaxSize().blockMovingTouches(leaving)
                            .then(if (leaving) Modifier.clearAndSetSemantics {} else Modifier)) { detail(current) }
                    }
                }
            }
        } else {
            SettingsStack(destination, content, back, index, detail)
        }
    }
}

@Composable
private fun SettingsIndex(
    query: String, screens: List<SettingPage>, matchingInfo: Boolean,
    split: Boolean, current: SettingPage?, menuScroll: ScrollState,
    engine: String?, active: Boolean, glass: Boolean,
    onQuery: (String) -> Unit, back: () -> Unit, about: () -> Unit, open: (SettingPage) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    SettingsPageFrame("设置", "返回浏览器", back, expand = !split,
        scrollState = menuScroll, glassEnabled = glass,
        actions = { PreferenceBarButton(about) { Icon(MaterialIcons.Outlined.Info, "关于与诊断") } }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = preferenceGutter)
            .padding(top = if (LocalMiuix.current && !split) 12.dp else 0.dp)
            .padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // The index stays composed behind toolbar editing on a wide window.
            // A covered field must not take keyboard focus during the transition.
            SettingsSearch(query, onQuery, active) {
                if (screens.isEmpty() && matchingInfo) about()
                else if (screens.size == 1 && !matchingInfo) open(screens.first())
                focus.clearFocus()
            }
            if (matchingInfo) SettingsGroup("") {
                SettingIndexRow(null, null, false, true, about)
            }
            if (screens.isEmpty() && !matchingInfo) Text("没有匹配的设置", Modifier.padding(16.dp), color = colors.onSurfaceVariant)
            for (group in settingGroups) {
                val visible = group.filter { it in screens }
                if (visible.isNotEmpty()) SettingsGroup("") {
                    for (page in visible) {
                        val value = when (page) {
                            SettingPage.BARS -> if (LocalMiuix.current) "MIUIX" else "Material"
                            SettingPage.SEARCH -> engine
                            else -> null
                        }
                        SettingIndexRow(page, value, page == current, !split) { open(page) }
                    }
                }
            }
        }
    }
}

/** One editable search box. No separate display state to swap in on the first tap. */
@Composable
private fun SettingsSearch(query: String, onQuery: (String) -> Unit, active: Boolean, search: () -> Unit) {
    BrowserSearchField(query, onQuery, "搜索设置", enabled = active, onSearch = search)
}

@Composable
private fun SettingsCategory(
    current: SettingPage, dataPage: DataPage?, onDataPage: (DataPage?) -> Unit,
    back: (() -> Unit)?, actions: BrowserActions, searchModel: SearchModel?,
    window: WindowLayout, bar: Toolbar?, writing: Boolean, error: String?,
    save: (Toolbar) -> Unit, edit: (Toolbar, ToolbarSection) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    if (current == SettingPage.DATA) {
        ProfileSettings(actions, dataPage, back, onDataPage,
            Modifier.fillMaxSize())
    } else if (current == SettingPage.VIDEO) {
        PlayerPreferencesPage(actions.options, "返回设置", back)
    } else SettingsPageFrame(current.title, "返回设置", back,
        scrollState = rememberScrollState(), glassEnabled = actions.options[Option.DOCK_BLUR]) {
        Column(Modifier.widthIn(max = 720.dp).fillMaxWidth()
            .padding(horizontal = preferenceGutter)
            .padding(top = if (LocalMiuix.current && back != null) 16.dp else 0.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)) {
            when (current) {
                SettingPage.BARS -> {
                    if (error != null) Text(error, color = colors.error, modifier = Modifier.semantics {
                        liveRegion = LiveRegionMode.Polite
                    })
                    InterfacePreferences(window, actions.options, bar, writing, save, edit)
                }
                SettingPage.SEARCH -> {
                    if (searchModel != null) {
                        val status by searchModel.state.collectAsState()
                        SettingsGroup("搜索引擎") {
                            val engines = status.catalog
                            if (engines != null) {
                                var scope by rememberSaveable { mutableStateOf<SearchScope?>(null) }
                                SettingLink("默认搜索引擎", engines.selected(SearchScope.GLOBAL).name,
                                    Icons.drawable.ic_search, !status.busy) { scope = SearchScope.GLOBAL }
                                SettingLink("主页搜索引擎", if (engines.home == null) "跟随默认"
                                    else engines.selected(SearchScope.HOME).name, Icons.drawable.ic_home, !status.busy) {
                                    scope = SearchScope.HOME
                                }
                                scope?.let { target ->
                                    SearchIcons(status.icons) {
                                        ChooseEngine(engines, target, { scope = null }) {
                                            scope = null
                                            if (it != engines) searchModel.save(it)
                                        }
                                    }
                                }
                            }
                            SettingLink("管理搜索引擎", "添加、编辑和排序", Icons.drawable.ic_search) {
                                actions.run(BrowserCommand.SEARCH_SETTINGS)
                            }
                        }
                        SettingsGroup("联网搜索") { SearchSuggestionToggle(searchModel) }
                    }
                    SettingsGroup("本机建议") { AddressSuggestions(actions.options) }
                    SettingsGroup("历史记录") { HistoryOptions(actions.options) }
                }
                SettingPage.ACCESSIBILITY -> AccessibilityPreferences(actions)
                SettingPage.WEB -> {
                    SettingsGroup("默认应用") {
                        DefaultBrowserPreference()
                        PasswordSettings(actions)
                    }
                    SettingsGroup("下载") { DownloadPreferences() }
                    SettingsGroup("网页显示") {
                        PageDefaults(actions)
                        SettingsSwitches(current, actions.options)
                    }
                }
                SettingPage.VIDEO -> Unit
                else -> Unit // Dedicated pages have their own scaffold.
            }
        }
    }
}

@Composable
internal fun SearchSuggestionToggle(model: SearchModel) {
    val state by model.state.collectAsState()
    state.catalog?.let { catalog ->
        SettingsToggle("搜索联想", "输入时向搜索引擎发送关键词。无痕模式和自定义搜索引擎下不发送。",
            catalog.onlineSuggestions, !state.busy) { model.save(catalog.copy(onlineSuggestions = it)) }
    }
    state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp)) }
}

internal val suggestionKeys = setOf(Option.SUGGEST_HISTORY, Option.SUGGEST_BOOKMARKS, Option.SUGGEST_TABS)

@Composable
internal fun AddressSuggestions(options: BrowserPreferences) {
    SettingsSwitches(SettingPage.SEARCH, options, keys = suggestionKeys)
}

@Composable
internal fun HistoryOptions(options: BrowserPreferences) {
    SettingsSwitches(SettingPage.SEARCH, options, keys = setOf(Option.SAVE_HISTORY, Option.SAVE_SEARCH_HISTORY))
}

@Composable
internal fun SettingsPageFrame(
    title: String, backLabel: String, back: (() -> Unit)?, modifier: Modifier = Modifier,
    scrollState: ScrollState? = null, glassEnabled: Boolean = false,
    expand: Boolean = back != null, actions: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    SettingsPageLayout(title, backLabel, back, modifier, expand = expand, glassEnabled = glassEnabled,
        isContentScrolled = { scrollState?.canScrollBackward == true }, actions = actions) { padding ->
        val viewport = Modifier.fillMaxSize()
        Column(
            (if (scrollState == null) viewport else viewport.browserVerticalScroll(scrollState)).padding(padding),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
    }
}

@Composable
internal fun SettingsPageLayout(
    title: String, backLabel: String, back: (() -> Unit)?, modifier: Modifier = Modifier,
    expand: Boolean = back != null, glassEnabled: Boolean = false,
    isContentScrolled: () -> Boolean, actions: (@Composable () -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    PreferenceScaffold(
        title = title, modifier = modifier, expand = expand,
        isContentScrolled = isContentScrolled, glassEnabled = glassEnabled,
        navigation = if (back == null) null else ({
            PreferenceBarButton(onClick = back) { Icon(painterResource(Icons.drawable.ic_back), backLabel) }
        }),
        actions = actions,
        materialBar = { PageHeader(title, backLabel, back, actions) },
        content = content,
    )
}

@Composable
internal fun PageHeader(title: String, backLabel: String, back: (() -> Unit)?,
    trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (back != null) IconButton(onClick = back) { Icon(painterResource(Icons.drawable.ic_back), backLabel) }
        Text(title, Modifier.weight(1f).padding(start = if (back == null) 14.dp else 4.dp).semantics { heading() },
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium))
        trailing?.invoke()
    }
}

@Composable
internal fun SettingLink(title: String, subtitle: String, icon: Int, enabled: Boolean = true,
    selected: Boolean = false, arrow: Boolean = true, action: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    if (LocalMiuix.current) {
        MiuixLink(title, subtitle.ifBlank { null }, enabled, arrow, selected, action)
        return
    }
    val textColor = if (selected) colors.onSecondaryContainer else colors.onSurface
    // The group already clips and paints its surface. Each link needs a single hit target.
    val secondary = colors.onSurfaceVariant.copy(alpha = if (enabled) 1f else .38f)
    Row(Modifier.fillMaxWidth().padding(horizontal = 5.dp, vertical = 2.dp)
        .then(if (selected) Modifier.background(colors.secondaryContainer, RoundedCornerShape(17.dp)) else Modifier)
        .then(if (arrow) Modifier else Modifier.semantics { this.selected = selected })
        .clickable(enabled = enabled, role = Role.Button, onClick = action)
        .heightIn(min = if (subtitle.isBlank()) 52.dp else 66.dp).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(painterResource(icon), null, Modifier.padding(horizontal = 3.dp).size(23.dp),
            tint = if (selected) colors.primary else secondary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = if (arrow) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleMedium,
                color = if (enabled) textColor else textColor.copy(alpha = .38f))
            if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = secondary)
        }
        if (arrow) Icon(painterResource(Icons.drawable.ic_arrow), null, Modifier.size(18.dp), tint = secondary)
    }
}

@Composable
private fun PasswordSettings(actions: BrowserActions) {
    var open by remember { mutableStateOf(false) }
    SettingLink("密码与自动填充", "系统密码管理器、账号保存与回填", R.drawable.ic_password) { open = true }
    if (!open) return
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var provider by remember { mutableStateOf<String?>(null) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                provider = android.provider.Settings.Secure.getString(context.contentResolver, "autofill_service")
                    ?.let { android.content.ComponentName.unflattenFromString(it)?.packageName }
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val pm = context.packageManager
    val launcher = provider?.let { pm.getLaunchIntentForPackage(it) }
    val label = provider?.let { name ->
        try { pm.getApplicationLabel(pm.getApplicationInfo(name, 0)).toString() }
        catch (_: android.content.pm.PackageManager.NameNotFoundException) { name }
    }
    fun launch(intent: android.content.Intent) {
        try { context.startActivity(intent) }
        catch (_: android.content.ActivityNotFoundException) { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_SETTINGS)) }
        catch (_: SecurityException) { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_SETTINGS)) }
    }
    BrowserSheet("密码与自动填充", { open = false }) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("系统自动填充 · " + (label ?: "未选择服务"))
            Text(if (provider != null) "普通网页的密码匹配、身份验证、保存和回填由当前系统服务处理。"
                else "选择系统密码管理器后，浏览器将通过 Android 自动填充服务保存和填写账号。")
            if (launcher != null) BrowserButton(style = ActionStyle.Outlined, onClick = { launch(launcher) }) { Text("打开系统密码管理器") }
            TextButton(onClick = {
                launch(android.content.Intent(if (Build.VERSION.SDK_INT >= 34) "android.settings.CREDENTIAL_PROVIDER"
                    else android.provider.Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE,
                    android.net.Uri.fromParts("package", context.packageName, null)))
            }) { Text("系统设置") }
        }
    }
}
