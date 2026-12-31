package silverpoetry.rainium.window

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import silverpoetry.rainium.design.R as Glyphs
import silverpoetry.rainium.design.menuSpring
import androidx.compose.animation.togetherWith

import silverpoetry.rainium.design.browserVerticalScroll
import silverpoetry.rainium.design.BrowserListItem
import androidx.activity.compose.BackHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.design.LocalMiuix
import silverpoetry.rainium.design.ToolbarPopup
import silverpoetry.rainium.design.ToolbarPopupAnchor
import silverpoetry.rainium.browser.BrowserCommand.*

internal val BrowserCommand.menuLabel: String get() = when (this) {
    NEW_PRIVATE -> "新建无痕"
    NEW_TAB -> "新建标签"
    CLOSE_TAB -> "关闭标签"
    HISTORY -> "历史"
    SHARE -> "分享"
    EXTENSIONS -> "扩展"
    else -> label
}

@Composable
internal fun toolWindowWidth(): Dp {
    val width = LocalWindowInfo.current.containerSize.width
    val safe = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val direction = LocalLayoutDirection.current
    return with(LocalDensity.current) {
        (width - safe.getLeft(this, direction) - safe.getRight(this, direction)).coerceAtLeast(0).toDp()
    }
}

@Composable
internal fun menuCaptionStyle(): androidx.compose.ui.text.TextStyle {
    val style = MaterialTheme.typography.labelMedium
    return if (LocalDensity.current.fontScale < 1.2f) style
        else style.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading)
}

/** The edit grid and the live menu always wrap at the same column. A four-
 * column phone menu remains the default. Make room for three full glyphs
 * per line when the system's large text would split basic commands. */
@Composable
internal fun menuColumns(wide: Boolean): Int {
    val width = toolWindowWidth()
    val space = menuWidth(wide, width) - 36.dp
    return (space / minimumToolWidth()).toInt().coerceIn(2, 4)
}

@Composable
internal fun menuWidth(wide: Boolean, width: Dp): Dp = when {
    wide -> minOf(412.dp, (width - 16.dp).coerceAtLeast(0.dp))
    LocalMiuix.current -> minOf(564.dp, (width - 20.dp).coerceAtLeast(0.dp))
    else -> minOf(584.dp, width)
}

@Composable
internal fun minimumToolWidth(): Dp {
    val character = with(LocalDensity.current) { MaterialTheme.typography.labelMedium.fontSize.toDp() + 1.dp }
    return maxOf(54.dp, character * 3 + 4.dp)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrowserMenu(commands: CommandContext, actions: BrowserActions, bar: Toolbar,
    choices: List<ExtensionShortcut>, openSettings: (() -> Unit)?, edit: ((ToolbarSection) -> Unit)?,
    anchor: ToolbarPopupAnchor?) {
    val wide = bar.kind == ToolbarKind.TABLET
    val columns = menuColumns(wide)
    val colors = MaterialTheme.colorScheme
    val page = commands.state
    val privateMode = commands.mode == BrowsingMode.PRIVATE
    val context = androidx.compose.ui.platform.LocalContext.current
    val byId = remember(choices) { choices.associateBy { it.id } }
    val entries = remember(bar, page.home, commands.mode, page.canBack, page.canForward, byId.keys, commands.privateVisibility) {
        bar.visibleMenu(page.home, commands.mode, page.canBack, page.canForward, byId.keys, commands.privateVisibility)
    }
    val header = remember(bar, page.home, commands.mode, page.canBack, page.canForward, byId.keys, commands.privateVisibility) {
        bar.visibleHeader(page.home, commands.mode, page.canBack, page.canForward, byId.keys, commands.privateVisibility)
    }
    fun activate(command: BrowserCommand) {
        when (command) {
            MENU_SETTINGS -> openSettings?.invoke() ?: actions.run(DIAGNOSTICS)
            EDIT_MENU -> edit?.invoke(ToolbarSection.MENU)
            EXTENSIONS -> if (privateMode || commands.hasExtensionCatalogs || !page.home) actions.menu.showExtensions()
                else actions.run(EXTENSIONS)
            BACK -> { actions.dismiss(); actions.run(BACK) }
            else -> actions.run(command)
        }
    }
    fun invokeExtension(item: ExtensionShortcut) {
        if (item.executable) actions.invoke(item) else actions.menu.showExtensions()
    }
    val entry = actions.menu.entry
    val shortcut = entry.shortcutId?.let(byId::get)
    val body = @Composable {
        // GlassTransformPopup owns its viewport and vertical scroll.
        val scroll = if (anchor == null) Modifier.browserVerticalScroll(rememberScrollState()) else Modifier
        AnimatedContent(entry.extensions, modifier = Modifier.fillMaxWidth().then(scroll),
            label = "menuPage", transitionSpec = {
                (fadeIn(menuSpring(true)) togetherWith fadeOut(menuSpring(false)))
                    .using(SizeTransform { _, _ -> BrowserMotion.step() })
            }) { showList ->
            Column(Modifier.fillMaxWidth().blockMovingTouches(showList != entry.extensions).padding(horizontal = 14.dp)
                .padding(bottom = 16.dp).semantics { paneTitle = if (showList) "扩展" else "浏览器菜单" }) {
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (showList && entry.shortcutId == null) IconButton(actions::backMenu) { Icon(painterResource(Glyphs.drawable.ic_back), "返回菜单") }
                    val title = if (!showList && MenuEntry.Tool(MENU_SETTINGS) !in header && MenuEntry.Tool(MENU_SETTINGS) !in entries && openSettings != null)
                        Modifier.clickable(onClickLabel = "设置", onClick = openSettings)
                    else if (!showList && edit != null) Modifier.clickable(onClickLabel = "编辑菜单") { edit(ToolbarSection.MENU) }
                    else Modifier
                    Text(if (showList) "扩展" else "菜单", Modifier.weight(1f).then(title).padding(start = 8.dp),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = if (LocalMiuix.current) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge)
                    if (showList) {
                        if (privateMode) {
                            if (openSettings != null) TextButton({
                                actions.showPrivateSettings = true
                                openSettings()
                            }) { Text("无痕扩展设置") }
                        } else TextButton({ actions.run(EXTENSIONS) }) { Text("扩展管理") }
                    } else {
                        header.forEach { item -> key(item) {
                            val slot = (item as? MenuEntry.Tool)?.command
                            val command = if (slot == REFRESH && page.loading) STOP else slot
                            val enabled = command == null || commands.enabled(command) && (slot != EDIT_MENU || edit != null)
                            if (slot == SHARE && enabled) MenuShare(Modifier, true, actions)
                            else IconButton(enabled = enabled, onClick = {
                                if (command != null) activate(command)
                                else byId[(item as MenuEntry.Addon).id]?.let(::invokeExtension)
                            }, modifier = Modifier.semantics {
                                contentDescription = if (slot == SITE) "网站信息" else item.label(byId)
                            }) {
                                MenuGlyph(if (command == STOP) MenuEntry.Tool(STOP) else item, actions, byId)
                            }
                        } }
                    }
                }
                if (showList) {
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp).heightIn(min = 46.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(if (privateMode) "已允许在无痕模式下运行" else "已启用", Modifier.weight(1f), color = colors.primary, style = MaterialTheme.typography.labelLarge)
                    }
                    if (choices.isEmpty()) Text(
                        when {
                            !page.extensionActionsReady -> "正在读取扩展…"
                            privateMode -> "暂无可在无痕模式下运行的扩展"
                            else -> "暂无已启用的扩展"
                        },
                        Modifier.padding(start = 12.dp, bottom = 12.dp), style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant)
                    else Surface(shape = RoundedCornerShape(20.dp), color = colors.surfaceContainerLow) {
                        Column {
                            for (item in choices) key(item.id) {
                                val run = item.executable
                                BrowserListItem(
                                    headlineContent = { Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                    supportingContent = if (run) null else ({ Text("当前网页不可用") }),
                                    leadingContent = { ExtensionIcon(actions, item) },
                                    modifier = Modifier.clickable(enabled = run) { actions.invoke(item) },
                                    containerColor = Color.Transparent,
                                )
                            }
                        }
                    }
                } else {
                    BrowserMenuGrid(entries, columns, byId, commands, actions,
                        changePins = edit?.let { { it(ToolbarSection.MENU) } }, activate = ::activate, invokeExtension = ::invokeExtension)
                }
            }
        }
    }
    MenuSurface(actions, wide, anchor, actions::backMenu, shortcut) {
        // Reset the inner page transition without restarting the outer glass transform.
        key(entry) { body() }
    }
}

/** The same menu is used in the live sheet and in the layout editor.
 * Keep measurement independent of selection, animation and availability. */
@Composable
internal fun BrowserMenuGrid(
    entries: List<MenuEntry>, columns: Int, byId: Map<String, ExtensionShortcut>,
    commands: CommandContext, actions: BrowserActions, editing: ToolEditing? = null,
    currentContext: Boolean = true, changePins: (() -> Unit)? = null, start: Int = 0,
    palette: Boolean = false, activate: (BrowserCommand) -> Unit = {}, invokeExtension: (ExtensionShortcut) -> Unit = {},
) {
    val page = commands.state
    val source = editing?.drag?.source ?: -1
    val items = if (editing == null && entries.isEmpty())
        listOf(MenuEntry.Tool(if (page.home) TABS else HOME)) else entries
    val rows = remember(items, columns) { items.chunked(columns) }
    val style = menuCaptionStyle()
    val em = with(LocalDensity.current) { style.fontSize.toDp() + 1.dp }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val maxChars = ((maxWidth / columns - 4.dp) / em).toInt().coerceAtLeast(1)
        val lines = if (maxChars < 5 || entries.any { it is MenuEntry.Addon && it.label(byId).length > maxChars }) 2 else 1
        Column(Modifier.fillMaxWidth()) {
            for ((row, line) in rows.withIndex()) {
                val offset = start + row * columns
                Row(Modifier.fillMaxWidth().zIndex(if (source in offset until offset + line.size) 1f else 0f)) {
                    for ((column, entry) in line.withIndex()) key(entry) {
                        val index = offset + column
                        val tile = Modifier.weight(1f).draggableTool(editing, index, 29.dp)
                            .clip(RoundedCornerShape(16.dp))
                        val editor = if (editing != null)
                            tile.selectableTool(editing, index, entry.label(byId), !palette) else null
                        when (entry) {
                            is MenuEntry.Tool -> {
                                val slot = entry.command
                                val command = if (slot == REFRESH && currentContext && page.loading) STOP else slot
                                val enabled = editing != null || commands.enabled(command)
                                if (editing == null && slot == SHARE && enabled) MenuShare(tile, false, actions)
                                else CommandTile(command, command.menuLabel, enabled, !palette,
                                    editor ?: tile.clickable(enabled = enabled, role = Role.Button) { activate(command) },
                                    currentContext && command == DESKTOP && page.desktop == true, lines,
                                    transfer = actions.takeIf { currentContext && editing == null &&
                                        command == DOWNLOADS && actions.hasTransfer(commands.mode) },
                                    transferMode = commands.mode)
                            }
                            is MenuEntry.Addon -> {
                                val item = byId.getValue(entry.id)
                                MenuTile(item.label, true, !palette, editor ?: tile.combinedClickable(
                                    role = Role.Button, onLongClickLabel = "调整菜单位置", onLongClick = changePins,
                                    onClick = { invokeExtension(item) },
                                ), false, lines) { ExtensionIcon(actions, item) }
                            }
                        }
                    }
                    repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun MenuGrip(actions: BrowserActions, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(40.dp).semantics {
        contentDescription = if (actions.menu.entry.extensions) "扩展手柄" else "菜单手柄"
        dismiss { actions.dismiss(); true }
    }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(32.dp, 4.dp).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .5f), CircleShape))
    }
}

@Composable
private fun MenuSurface(actions: BrowserActions, wide: Boolean, anchor: ToolbarPopupAnchor?,
    close: () -> Unit, shortcut: ExtensionShortcut?, content: @Composable () -> Unit) {
    val shown = actions.menuOpen
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val motion = remember(wide, anchor) { MenuMotion(scope, initial = if (anchor == null) 0f else 1f) }
    LaunchedEffect(shown, motion) {
        if (anchor == null) motion.settle(shown) else if (!shown) motion.settle(true)
    }
    if (anchor != null) {
        // Only a deliberate handle drag offsets the panel. The library animates
        // the actual glass bounds, icon and content, including interrupted closes.
        Box(Modifier.fillMaxSize()) {
            ToolbarPopup(
                anchor = anchor, show = shown, onDismissRequest = close,
                width = menuWidth(wide, toolWindowWidth()), wide = wide,
                modifier = if (wide) Modifier else Modifier.drawWithContent {
                    val offset = motion.height * (1f - motion.fraction)
                    if (offset == 0f) drawContent()
                    else translate(top = offset) { this@drawWithContent.drawContent() }
                },
                onMeasured = { motion.height = it.height },
                icon = {
                    if (shortcut == null) ToolbarGlyph(MENU)
                    else ExtensionIcon(actions, shortcut, size = 21.dp)
                },
            ) {
                if (!wide) MenuGrip(actions, Modifier.menuHandle(motion, actions, close, gripOnly = true))
                content()
            }
        }
        return
    }

    // Material keeps its bottom sheet on phones and top-end surface on tablets.
    BackHandler(enabled = shown, onBack = close)
    val hidden = Modifier.clearAndSetSemantics {}.focusProperties { canFocus = false }
    Box(Modifier.fillMaxSize().graphicsLayer {
        alpha = motion.fraction * (if (wide) .19f else BrowserMotion.dim)
    }.background(colors.scrim).then(if (shown) Modifier.clickable(
        indication = null, interactionSource = null, onClick = close) else hidden))
    val area = if (wide) Modifier.fillMaxSize().safeDrawingPadding().padding(top = TabletNavigationHeight + 4.dp)
        .padding(horizontal = 12.dp)
    else Modifier.fillMaxSize().statusBarsPadding().displayCutoutPadding().padding(top = 24.dp).clipToBounds()
    val parked by remember(motion) { derivedStateOf { motion.fraction == 0f } }
    val settled by remember(motion) { derivedStateOf { motion.fraction == 1f } }
    val interaction = when {
        !shown -> hidden.blockMovingTouches(!parked)
        wide -> Modifier
        else -> Modifier.menuHandle(motion, actions, close)
    }
    Box(area.then(interaction), contentAlignment = if (wide) Alignment.TopEnd else Alignment.BottomCenter) {
        Surface(
            modifier = (if (wide) Modifier.width(412.dp) else Modifier.widthIn(max = 584.dp).fillMaxWidth())
                .onSizeChanged { motion.height = it.height.toFloat() }
                .graphicsLayer {
                    val p = motion.fraction
                    if (wide) {
                        transformOrigin = TransformOrigin(.96f, 0f)
                        val start = (48.dp.toPx() / size.width.coerceAtLeast(1f)).coerceAtMost(1f)
                        scaleX = start + (1f - start) * p
                        scaleY = scaleX
                        alpha = (p * 4f).coerceIn(0f, 1f)
                        translationY = if (p == 0f) size.height + 32.dp.toPx() else 0f
                    } else translationY = size.height * (1f - p)
                }.then(if (!settled) Modifier.clearAndSetSemantics {} else Modifier),
            shape = if (wide) RoundedCornerShape(24.dp) else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = colors.surface,
            contentColor = colors.onSurface,
            shadowElevation = if (wide) 5.dp else 0.dp,
        ) {
            Column(if (wide) Modifier else Modifier.navigationBarsPadding()) {
                if (!wide) MenuGrip(actions)
                content()
            }
        }
    }
}

@Composable
internal fun CommandTile(command: BrowserCommand, title: String, enabled: Boolean, highlighted: Boolean,
    modifier: Modifier, selected: Boolean = false, lines: Int = 1, transfer: BrowserActions? = null,
    transferMode: BrowsingMode = BrowsingMode.REGULAR) {
    MenuTile(title, enabled, highlighted, modifier, selected, lines) {
        if (transfer != null) TransferGlyph(transfer, transferMode) else ToolbarGlyph(command)
    }
}

@Composable
private fun MenuTile(title: String, enabled: Boolean, highlighted: Boolean, modifier: Modifier,
    selected: Boolean, lines: Int, icon: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val ink = if (selected) colors.primary else colors.onSurface
    val fill = when {
        selected -> colors.secondaryContainer
        highlighted && LocalMiuix.current -> colors.onSurface.copy(alpha = .045f)
        highlighted -> colors.surfaceContainerLow
        else -> Color.Transparent
    }
    CompositionLocalProvider(LocalContentColor provides if (enabled) ink else ink.copy(alpha = .38f)) {
        Column(modifier.padding(vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.Top)) {
            Box(Modifier.size(if (highlighted) 40.dp else 32.dp).background(fill,
                    if (silverpoetry.rainium.design.LocalMiuix.current) CircleShape else RoundedCornerShape(15.dp)),
                contentAlignment = Alignment.Center) { icon() }
            Text(title, Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                style = menuCaptionStyle(), textAlign = TextAlign.Center,
                minLines = lines, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun MenuGlyph(item: MenuEntry, actions: BrowserActions, byId: Map<String, ExtensionShortcut>) {
    when (item) {
        is MenuEntry.Addon -> byId[item.id]?.let { ExtensionIcon(actions, it) }
        is MenuEntry.Tool -> when (item.command) {
            SITE -> Icon(painterResource(R.drawable.ic_info), null, Modifier.size(24.dp))
            else -> ToolbarGlyph(item.command)
        }
    }
}

@Composable
private fun MenuShare(modifier: Modifier, compact: Boolean, actions: BrowserActions) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        if (compact) IconButton({ expanded = true }) { Icon(painterResource(SHARE.glyph), "分享") }
        else CommandTile(SHARE, "分享", true, true, Modifier.fillMaxWidth().clickable { expanded = true })
        DropdownMenu(expanded, { expanded = false }, shape = RoundedCornerShape(20.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 0.dp, shadowElevation = 5.dp) {
            for (choice in listOf(SHARE, SHARE_QR)) {
                DropdownMenuItem(text = { Text(choice.label) }, leadingIcon = { ToolbarGlyph(choice) },
                    modifier = Modifier.padding(horizontal = 4.dp).clip(RoundedCornerShape(14.dp)),
                    onClick = { expanded = false; actions.run(choice) })
            }
        }
    }
}
