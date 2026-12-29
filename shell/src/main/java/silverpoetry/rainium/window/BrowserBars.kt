package silverpoetry.rainium.window

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons as Symbols
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.browser.BrowserCommand.*
import silverpoetry.rainium.design.R as Icons

@Composable
internal fun PageProgress(loading: Boolean, modifier: Modifier = Modifier) {
    if (loading) LinearProgressIndicator(modifier.fillMaxWidth().height(2.dp))
}

internal val BrowserCommand.label: String get() = when (this) {
    BACK -> "后退"
    FORWARD -> "前进"
    HOME -> "主页"
    ADDRESS -> "地址栏"
    TABS -> "标签页"
    MENU -> "菜单"
    REFRESH -> "刷新"
    STOP -> "停止加载"
    NEW_TAB -> "新建标签页"
    NEW_PRIVATE -> "新建无痕标签页"
    HISTORY -> "浏览历史"
    EXTENSIONS -> "扩展管理"
    BOOKMARKS -> "书签"
    SAVE_BOOKMARK -> "收藏此页"
    SHARE -> "分享链接"
    PRINT -> "打印"
    OPEN_FILE -> "打开文件"
    SITE -> "网站设置"
    CLOSE_TAB -> "关闭当前标签"
    NEXT_TAB -> "下一个标签"
    PREVIOUS_TAB -> "上一个标签"
    SEARCH_SETTINGS -> "搜索设置"
    HOME_SEARCH -> "主页搜索"
    DOWNLOADS -> "下载"
    FIND -> "页内查找"
    DESKTOP -> "电脑版"
    TEXT_SIZE -> "网页缩放"
    VIDEOS -> "本页视频"
    PIN_HOME -> "添加到主页"
    DIAGNOSTICS -> "关于与诊断"
}

@Composable
internal fun ToolbarGlyph(command: BrowserCommand, count: Int? = null) {
    if (command == TABS && count != null) {
        Box(Modifier.size(24.dp).border(2.dp, LocalContentColor.current, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center) {
            Text(if (count > 99) "99+" else count.toString(), style = MaterialTheme.typography.labelSmall,
                maxLines = 1)
        }
        return
    }
    val icon = when (command) {
        BACK -> Symbols.AutoMirrored.Outlined.ArrowBack
        FORWARD -> Symbols.AutoMirrored.Outlined.ArrowForward
        NEXT_TAB -> Symbols.Outlined.SkipNext
        PREVIOUS_TAB -> Symbols.Outlined.SkipPrevious
        HOME -> Symbols.Outlined.Home
        MENU -> Symbols.Outlined.Menu
        SEARCH_SETTINGS -> Symbols.Outlined.ManageSearch
        SITE -> Symbols.Outlined.Tune
        HISTORY -> Symbols.Outlined.History
        EXTENSIONS -> Symbols.Outlined.Extension
        BOOKMARKS -> Symbols.Outlined.Bookmarks
        SAVE_BOOKMARK -> Symbols.Outlined.BookmarkAdd
        SHARE -> Symbols.Outlined.Share
        PRINT -> Symbols.Outlined.Print
        OPEN_FILE -> Symbols.Outlined.FolderOpen
        REFRESH -> Symbols.Outlined.Refresh
        STOP, CLOSE_TAB -> Symbols.Outlined.Close
        NEW_TAB -> Symbols.Outlined.AddBox
        NEW_PRIVATE -> Symbols.Outlined.VisibilityOff
        TABS -> Symbols.Outlined.Tab
        DESKTOP -> Symbols.Outlined.DesktopWindows
        DOWNLOADS -> Symbols.Outlined.FileDownload
        FIND -> Symbols.Outlined.FindInPage
        TEXT_SIZE -> Symbols.Outlined.ZoomIn
        VIDEOS -> Symbols.Outlined.SmartDisplay
        PIN_HOME -> Symbols.Outlined.AddToHomeScreen
        else -> Symbols.Outlined.Search
    }
    Icon(icon, null)
}

internal val PrivateBarSurface = androidx.compose.ui.graphics.Color(0xFF1C2535)
private val PrivateBarField = androidx.compose.ui.graphics.Color(0xFF303D53)
internal val PrivateBarInk = androidx.compose.ui.graphics.Color(0xFFF1F4FC)

internal val PrivateBrowserColors = androidx.compose.material3.darkColorScheme(
    primary = androidx.compose.ui.graphics.Color(0xFFB6CCFA),
    onPrimary = androidx.compose.ui.graphics.Color(0xFF192F55),
    primaryContainer = androidx.compose.ui.graphics.Color(0xFF324971),
    onPrimaryContainer = PrivateBarInk,
    secondaryContainer = androidx.compose.ui.graphics.Color(0xFF35445E),
    onSecondaryContainer = PrivateBarInk,
    background = PrivateBarSurface,
    onBackground = PrivateBarInk,
    surface = PrivateBarSurface,
    onSurface = PrivateBarInk,
    onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFFC2CBE0),
    surfaceContainerLowest = androidx.compose.ui.graphics.Color(0xFF141C2B),
    surfaceContainerLow = androidx.compose.ui.graphics.Color(0xFF202A3B),
    surfaceContainer = PrivateBarField,
    surfaceContainerHigh = androidx.compose.ui.graphics.Color(0xFF394760),
    surfaceContainerHighest = androidx.compose.ui.graphics.Color(0xFF43516A),
    outline = androidx.compose.ui.graphics.Color(0xFF9AA7C0),
    outlineVariant = androidx.compose.ui.graphics.Color(0xFF536079),
)

internal val NavigationRowHeight = 60.dp

// Shared by floating controls, the editor and tab strip. The light fallback
// matches the rail, while dark and private palettes keep their raised surface.
internal val ColorScheme.tabletControl get() = if (surface.luminance() > .5f) surface else surfaceContainer

/** Presentation and editing share one control per position, including the
 * address and its pinned extensions. Only the pointer policy changes. */
@Composable
internal fun NavigationBar(
    commands: CommandContext, actions: BrowserActions, online: Boolean, toolbar: Toolbar,
    fit: ToolbarFit, modifier: Modifier = Modifier, addressSlot: Modifier = Modifier,
    editing: BarEditing? = null, managePins: (() -> Unit)? = null,
    pinAnchors: Map<String, silverpoetry.rainium.design.ToolbarPopupAnchor?> = emptyMap(),
    menuButton: Modifier = Modifier, motion: DockMotion? = null, editGap: ((Int) -> Unit)? = null,
) {
    val wide = toolbar.kind == ToolbarKind.TABLET
    val height = if (wide) TabletNavigationHeight else NavigationRowHeight
    val dock = fit.floating
    val liquid = dock && actions.options[Option.LIQUID_BAR] && actions.options[Option.DOCK_BLUR] &&
        silverpoetry.rainium.design.supportsGlass()
    val indication = androidx.compose.foundation.LocalIndication.current
    val top = fit.tabletBar
    val editingAddress = editing == null && actions.panel == ADDRESS
    val mode = commands.mode
    val count = commands.modeTabs.size
    val history = rememberHistoryMotion(fit, editing != null, commands.enabled(FORWARD))
    val cells = history?.pair?.cells ?: fit.cells
    val reduced = history != null && history.pair.inserted &&
        top == null && (history.enabled || history.visible)
    val hostWidth = fit.addressDp - if (reduced) HistoryPair.BUTTON else 0
    val transfer = editing == null && !editingAddress && actions.hasTransfer(mode)
    val needShortcut = transfer && fit.cells.none { it.command == DOWNLOADS }
    // Never squeeze a security warning or mutate a saved toolbar during a transfer.
    val shortcut = needShortcut && hostWidth >= 112 &&
        (commands.state.home || !online || addressCaution(commands.state) == null || hostWidth >= 184)
    val colors = MaterialTheme.colorScheme
    val ink = if (mode == BrowsingMode.PRIVATE) PrivateBarInk else colors.onSurface
    val limited = if (dock) Modifier.widthIn(max = ToolbarFit.MAX_FLOATING_DP.dp) else Modifier
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(limited.fillMaxWidth().padding(horizontal = fit.outerDp.dp)) {
            val moving = motion?.takeIf { dock || top != null }
            val compactHost = if (top != null) top.hostWidth < (if (shortcut) 208 else 160)
                else shortcut || hostWidth < 88 || dock && fit.cells.count { it.zone == DockZone.PAGE } > 2
            val caution = if (online) addressCaution(commands.state) else null
            val origin = if (moving != null) commands.originLabel(caution) else ""
            val swipes = toolbar.swipes.takeIf { editing == null && actions.options[Option.SWIPE_UP] }.orEmpty()
            if (top != null || dock) {
                ToolbarSurfaces(fit, commands, actions, history, moving, shortcut,
                    commands.state.showProgress && editing == null, editingAddress, addressSlot,
                    compactHost || !online, origin, caution, swipes[ADDRESS])
            }
            if (moving?.compact != true) Row(
                Modifier.fillMaxWidth().retreat(moving?.progress, tablet = wide), verticalAlignment = Alignment.CenterVertically,
            ) {
                for ((i, cell) in cells.withIndex()) {
                    val slot = cell.command
                    if (i > 0 && cells[i - 1].zone != cell.zone) Spacer(Modifier.width(fit.gapDp.dp))
                    if (history != null && slot == FORWARD && !history.visible) continue
                    key(cell.entry ?: cell.position) {
                        val center = top != null && cell.zone == DockZone.PAGE
                        if (top != null && center && cells.getOrNull(i - 1)?.zone != DockZone.PAGE) {
                            Spacer(Modifier.beforeTabletAddress(top, history))
                        }
                        val removable = cell.entry != null && slot !in Toolbar.anchors
                        val weight = if (slot == ADDRESS) Modifier.weight(1f)
                            else if (history != null) with(history) { Modifier.slot(cell) } else Modifier.width(48.dp)
                        if (center && editingAddress) Spacer(weight.height(height))
                        else Row(weight.draggableTool(editing, i, height / 2).height(height),
                            verticalAlignment = Alignment.CenterVertically) {
                            val tap = when {
                                slot == REFRESH && commands.state.loading -> STOP
                                slot == MENU && !commands.enabled(MENU) -> BrowserCommand.newTab(mode)
                                slot == NEW_TAB -> BrowserCommand.newTab(mode)
                                else -> slot
                            }
                            val enabled = tap == null || commands.enabled(tap)
                            val hold = slot?.let { (fit.dock?.holds ?: toolbar.holds)[it] }?.let {
                                if (it == NEW_TAB) BrowserCommand.newTab(mode) else it
                            }?.takeIf(commands::enabled)
                            val base = Modifier.clip(CircleShape)
                            val control = when {
                                editing != null -> base.selectableTool(editing, i, cell.extension?.label ?: slot?.label ?: "添加", removable)
                                tap == null -> base.clickable(enabled = editGap != null, role = Role.Button) {
                                    editGap?.invoke(cell.position)
                                }
                                else -> base.swipeTarget(actions.gestures, tap, swipes[slot]?.let {
                                    if (it == NEW_TAB) BrowserCommand.newTab(mode) else it
                                }, tap == ADDRESS && dock)
                                    .combinedClickable(interactionSource = null,
                                        indication = if (liquid && tap == ADDRESS) null else indication,
                                        enabled = enabled || hold != null, role = Role.Button,
                                        onLongClickLabel = hold?.label,
                                        onLongClick = hold?.let { command -> { actions.run(command); Unit } },
                                        onClick = { if (enabled) actions.run(tap) })
                            }
                            val addon = cell.extension
                            if (addon != null) {
                                val label = (if (addon.executable) "运行扩展 " else "查看扩展 ") + addon.title
                                val target = if (editing != null) control else base.clickable(role = Role.Button) {
                                    actions.invokePinned(addon)
                                }.semantics { contentDescription = label }
                                Box(Modifier.then(pinAnchors[addon.id]?.button ?: Modifier).then(target).size(48.dp),
                                    contentAlignment = Alignment.Center) { ExtensionIcon(actions, addon, size = 21.dp) }
                            } else if (slot == ADDRESS) {
                                // Pins precede the host in the grouped bar and follow it in Material.
                                val offset = if (wide) {
                                    val pins = fit.pinned.size * 48
                                    val start = fit.addressIndex * 48 + if (top != null) top.beforeAddress + pins else 0
                                    val end = (fit.cells.lastIndex - fit.addressIndex) * 48 + if (top != null)
                                        top.afterAddress + (if (top.newTab) 48 else 0) else pins
                                    (end - start + if (shortcut) 48 else 0) * .5f
                                } else 0f
                                val host = Modifier.weight(1f).then(if (top == null) addressSlot else Modifier).then(control)
                                if (top == null && moving == null) AddressPill(commands, online, host, wide, dock, compactHost, offset)
                                if (!dock) for (item in fit.pinned) key(item.id) {
                                    val description = when {
                                        editing != null -> "管理固定扩展 "
                                        item.executable -> "运行扩展 "
                                        else -> "查看扩展 "
                                    }
                                    IconButton(onClick = {
                                        if (editing == null) actions.invokePinned(item) else managePins?.invoke()
                                    }, enabled = editing == null || editing.free && managePins != null,
                                        modifier = (pinAnchors[item.id]?.button ?: Modifier).size(48.dp)
                                            .semantics { contentDescription = description + item.title }) {
                                        ExtensionIcon(actions, item)
                                    }
                                }
                                if (moving != null) {
                                    // The text is painted inside the moving island. Keep its actual action
                                    // between the pins and the trailing controls, with one accessible name.
                                    Box(host.height(48.dp).semantics { contentDescription = origin })
                                } else if (top != null) AddressPill(commands, online, host,
                                    wide = true, dock = true, compactHost = compactHost, offsetDp = offset)
                                if (shortcut) {
                                    IconButton(onClick = actions::showDownloads, modifier = Modifier.size(48.dp)
                                        .semantics { contentDescription = if (actions.needsReview(mode)) "有文件待确认保存" else "查看下载进度" }) {
                                        TransferGlyph(actions, mode)
                                    }
                                }
                            } else {
                                val semantics = if (editing != null) Modifier else Modifier.semantics {
                                    contentDescription = tap?.label ?: "添加按钮"
                                }
                                val trigger = if (tap == MENU && editing == null) menuButton else Modifier
                                Box(trigger.then(control).size(48.dp).then(semantics), contentAlignment = Alignment.Center) {
                                    val color = when {
                                        editing?.selected == i || editing?.empty == i -> colors.primary
                                        enabled -> ink
                                        else -> ink.copy(alpha = .38f)
                                    }
                                    CompositionLocalProvider(LocalContentColor provides color) {
                                        if (tap == null) Icon(Symbols.Outlined.Add, null)
                                        else if (transfer && tap == DOWNLOADS) TransferGlyph(actions, mode)
                                        else if (needShortcut && !shortcut && tap == MENU) TransferGlyph(actions, mode, MENU)
                                        else ToolbarGlyph(tap, count)
                                    }
                                }
                            }
                        }
                        if (top != null && center && cells.getOrNull(i + 1)?.zone != DockZone.PAGE) {
                            Spacer(Modifier.width(top.afterAddress.dp))
                            if (top.newTab) AddTabletTab(mode, actions, enabled = editing == null)
                        }
                    }
                }
            }
        }
    }
}

private fun CommandContext.originLabel(caution: String?): String = buildString {
    if (mode == BrowsingMode.PRIVATE) append("无痕 · ")
    if (caution != null) append(caution).append(" · ")
    append(addressHost(state.address).ifEmpty { "地址栏" })
}

/** The host is the last child. Keep its midpoint fixed when a favicon arrives or
 * one side has more actions. Clamp the whole group before it could cover a tool. */
private class CenterHost(private val offsetDp: Float) : Arrangement.Horizontal {
    override fun Density.arrange(totalSize: Int, sizes: IntArray, layoutDirection: LayoutDirection, outPositions: IntArray) {
        if (sizes.isEmpty()) return
        val group = sizes.sum()
        val end = (totalSize + sizes.last()) / 2 + offsetDp.dp.roundToPx()
        var x = (end - group).coerceIn(0, (totalSize - group).coerceAtLeast(0))
        for (index in sizes.indices) {
            outPositions[index] = if (layoutDirection == LayoutDirection.Ltr) x else totalSize - x - sizes[index]
            x += sizes[index]
        }
    }
}

private fun addressCaution(state: WindowState): String? = when {
    state.connection == Connection.DANGEROUS -> "不安全"
    state.networkFailure != null -> "未连接"
    state.connection == Connection.WARNING -> "注意"
    state.address.startsWith("http://", true) -> "HTTP"
    else -> null
}

@Composable
internal fun TransferGlyph(actions: BrowserActions, mode: BrowsingMode, command: BrowserCommand = DOWNLOADS) {
    if (actions.needsReview(mode)) {
        Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
            ToolbarGlyph(command)
            Box(Modifier.align(Alignment.TopEnd).size(8.dp).background(MaterialTheme.colorScheme.error, CircleShape))
        }
        return
    }
    val task = actions.downloading
    if (task == null) {
        ToolbarGlyph(command)
        return
    }
    val ratio = if (task.total > 0) (task.received.toDouble() / task.total).coerceIn(0.0, 1.0).toFloat() else null
    val ink = LocalContentColor.current
    Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
        val track = ink.copy(alpha = .14f)
        if (ratio == null) CircularProgressIndicator(Modifier.fillMaxSize(), color = ink,
            strokeWidth = 2.dp, trackColor = track)
        else CircularProgressIndicator({ ratio }, Modifier.fillMaxSize(), color = ink,
            strokeWidth = 2.dp, trackColor = track)
        Icon(if (command == MENU) Symbols.Outlined.Menu else Symbols.Outlined.FileDownload, null,
            Modifier.size(19.dp))
    }
}

@Composable
private fun AddressPill(
    commands: CommandContext, online: Boolean, modifier: Modifier, wide: Boolean, dock: Boolean, compactHost: Boolean, offsetDp: Float,
) {
    val state = commands.state
    val colors = MaterialTheme.colorScheme
    val privateMode = commands.mode == BrowsingMode.PRIVATE
    val controlHeight = if (wide && !dock) 40.dp else 48.dp
    Surface(shape = CircleShape, modifier = modifier.height(controlHeight),
        color = if (dock) Color.Transparent else if (privateMode) PrivateBarField else colors.surfaceContainer,
        contentColor = if (privateMode) PrivateBarInk else colors.onSurface) {
        Row(Modifier.fillMaxSize().padding(horizontal = if (dock) 6.dp else 12.dp),
            horizontalArrangement = if (wide) remember(offsetDp) { CenterHost(offsetDp) } else Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically) {
            val label = when {
                state.home -> "搜索"
                state.extensionManager -> "扩展管理"
                !online -> state.address.ifEmpty { "本地测试页" }
                state.address.isEmpty() -> if (state.loading) "正在加载" else "地址栏"
                else -> addressHost(state.address)
            }
            val caution = addressCaution(state)
            if (!state.home && online && caution != null) {
                Text(caution, modifier = Modifier.padding(end = 6.dp),
                    color = if (privateMode) PrivateBarInk else colors.error,
                    style = MaterialTheme.typography.labelSmall)
            } else if (dock && state.home && !privateMode) {
                Icon(Symbols.Outlined.Search, null, Modifier.padding(end = 4.dp).size(17.dp), tint = colors.onSurfaceVariant)
            } else if (!state.home && online && !privateMode && !compactHost) {
                OriginIcon(state.selected?.let { state.origins[it.id] }, Modifier.padding(end = 8.dp).size(18.dp)) {}
            }
            Text(if (privateMode) "无痕 · " + label else label,
                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
