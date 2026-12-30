package silverpoetry.rainium.window

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.design.ActionStyle
import silverpoetry.rainium.design.BrowserButton
import silverpoetry.rainium.design.BrowserSwitch
import silverpoetry.rainium.design.browserVerticalScroll
import silverpoetry.rainium.design.preferenceGutter
import silverpoetry.rainium.platform.HomeImages

private enum class Step(val title: String) {
    HOME("选择主页壁纸"), BROWSING("浏览与搜索"), PRIVACY("隐私与无痕"), EXTENSIONS("扩展"),
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun SetupGuide(
    actions: BrowserActions, kind: ToolbarKind, initial: HomeLayout?, store: HomeImages?,
    saved: (HomeLayout) -> Unit, engine: String?, search: (() -> Unit)?,
    active: Boolean, close: () -> Unit, openStore: (String) -> Unit,
) {
    var step by rememberSaveable { mutableStateOf(Step.HOME) }
    val session = if (initial != null && store != null) remember(initial) { HomeEditSession(initial) } else null
    val commands = if (session != null && store != null) rememberHomeEditCommands(session, store, {
        saved(it)
        step = Step.BROWSING
    }, close) else null
    val busy = session?.busy == true
    val framing = session?.framing
    val colors = MaterialTheme.colorScheme
    val steps = Step.entries
    fun back() {
        when {
            busy -> Unit
            framing != null -> session.finishFraming(false)
            session?.sheet == HomeSheet.BING -> session.show(null)
            step != Step.HOME -> step = steps[step.ordinal - 1]
            else -> close()
        }
    }
    BackHandler(enabled = active) { back() }
    LaunchedEffect(active) {
        if (active) {
            withFrameNanos { }
            actions.introductionSeen()
        }
    }
    Surface(Modifier.fillMaxSize(), color = colors.surfaceContainerLow) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).widthIn(max = 680.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.widthIn(max = 660.dp).fillMaxWidth().padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("Rainium", style = MaterialTheme.typography.titleMedium, color = colors.primary)
                Spacer(Modifier.weight(1f))
                if (step != Step.EXTENSIONS) TextButton(close, enabled = active && !busy) { Text("跳过") }
            }
            Row(Modifier.widthIn(max = 660.dp).fillMaxWidth().padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (page in steps) Spacer(Modifier.weight(1f).height(4.dp)
                    .background(if (page <= step) colors.primary else colors.outline.copy(alpha = .2f), CircleShape))
            }
            key(step) {
                Column(Modifier.weight(1f).widthIn(max = 660.dp).fillMaxWidth()
                    .browserVerticalScroll(rememberScrollState()).padding(horizontal = preferenceGutter, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(step.title, Modifier.padding(horizontal = 6.dp), style = MaterialTheme.typography.headlineMedium)
                    when (step) {
                        Step.HOME -> if (session != null && store != null) WallpaperPanel(session, store)
                            else Text("可稍后从主页右上角编辑壁纸。")
                        Step.BROWSING -> {
                            SettingsGroup("浏览器") {
                                DefaultBrowserPreference()
                                if (search != null) SettingLink("搜索引擎", engine.orEmpty(), R.drawable.ic_page, action = search)
                            }
                            SettingsGroup("网页") {
                                SettingsSwitches(SettingPage.WEB, actions.options,
                                    keys = setOf(Option.AUTO_DARK, Option.WEB_TOP_UNDERLAY))
                            }
                            SettingsGroup("工具栏") {
                                fun set(key: Option, value: Boolean) = actions.options.set(key, value)
                                SettingsToggle("背景模糊", null, actions.options[Option.DOCK_BLUR]) { set(Option.DOCK_BLUR, it) }
                                SettingsToggle("液态玻璃", "滑动地址栏时显示折射效果", actions.options[Option.LIQUID_BAR]) {
                                    set(Option.LIQUID_BAR, it)
                                }
                            }
                        }
                        Step.PRIVACY -> {
                            SettingsGroup("普通浏览") {
                                SettingsSwitches(SettingPage.SEARCH, actions.options,
                                    keys = setOf(Option.SAVE_HISTORY, Option.SAVE_SEARCH_HISTORY))
                            }
                            PrivateSettings(actions)
                        }
                        Step.EXTENSIONS -> {
                            val manager = rememberExtensionManager(actions)
                            val installed = manager.inventory?.items.orEmpty()
                            if (installed.isNotEmpty()) SettingsGroup("已安装") {
                                installed.forEach { entry ->
                                    key(entry.item.id) {
                                        ExtensionIdentity(manager, entry) {
                                            Box(Modifier.semantics { contentDescription = entry.item.name }) {
                                                BrowserSwitch(entry.enabled,
                                                    if (entry.canChange && !manager.busy) ({ allow ->
                                                        manager.perform {
                                                            actions.changeExtension(entry.item, if (allow)
                                                                ExtensionChange.ENABLE else ExtensionChange.DISABLE)
                                                        }
                                                    }) else null)
                                            }
                                        }
                                    }
                                }
                            }
                            ExtensionSuggestions(manager, openStore)
                            if (manager.error != null) ExtensionNote(manager.error.orEmpty())
                            ExtensionNote("可在“设置 → 扩展管理”中查看权限、安装或移除扩展。")
                        }
                    }
                }
            }
            Row(Modifier.widthIn(max = 660.dp).fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (step != Step.HOME) BrowserButton(::back, Modifier.weight(1f), enabled = !busy && active,
                    style = ActionStyle.Tonal) { Text("上一步") }
                BrowserButton({
                    when {
                        step == Step.HOME && commands != null && commands.session.draft != initial -> commands.save()
                        step == Step.EXTENSIONS -> close()
                        else -> step = steps[step.ordinal + 1]
                    }
                }, Modifier.weight(1f), enabled = active && !busy) {
                    Text(when {
                        step == Step.EXTENSIONS -> "完成"
                        step == Step.HOME && session != null && session.draft != initial -> "应用并继续"
                        else -> "下一步"
                    })
                }
            }
        }
        if (session != null && store != null && step == Step.HOME) {
            if (session.sheet == HomeSheet.BING) HomeEditorOverlay(session, kind, store)
            if (framing != null) {
                val size = LocalWindowInfo.current.containerSize
                val picture = rememberWallpaper(store, framing,
                    WallpaperSize(size.width.coerceAtLeast(1), size.height.coerceAtLeast(1)).bucket(),
                    session.image(framing)).image
                Box(Modifier.fillMaxSize().background(colors.surface)) {
                    HomeScene(session, framing, picture, session.editingPrivate)
                    WallpaperPan(session, picture)
                    Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding()) {
                        WallpaperControls(session, 64.dp)
                    }
                }
            }
        }
    }
}
