package silverpoetry.rainium.window

import silverpoetry.rainium.design.browserVerticalScroll
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.design.reorderKeys

internal class DockEditing(
    val drag: DockDrag,
    val fit: ToolbarFit,
    override val selected: Int,
    override val empty: Int,
    override val free: Boolean,
    val incoming: MenuEntry?,
    val arrival: ToolArrival?,
    val arrived: (ToolArrival) -> Unit,
    val tap: (Int) -> Unit,
    val remove: (Int) -> Unit,
    val move: (Int, Int) -> Boolean,
) : BarEditing

@Composable
internal fun Modifier.dockButton(edit: DockEditing, index: Int, label: String, removable: Boolean): Modifier {
    val cell = edit.fit.cells[index]
    val active = if (edit.drag.lifted != null) cell.entry == edit.drag.lifted?.entry
        else index == edit.selected || index == edit.empty
    val target = edit.arrival?.takeIf { it.index == index }
    val color = MaterialTheme.colorScheme.primary
    val highlight = animateFloatAsState(when {
        active -> .18f
        edit.incoming != null && (removable || cell.entry == null) -> .10f
        else -> 0f
    }, label = "Dock target")
    return toolArrival(target, edit.arrived).reorderKeys(vertical = false) { step ->
        edit.free && edit.move(index, index + step)
    }.drawWithContent {
        drawContent()
        if (highlight.value > 0) drawRoundRect(color, cornerRadius = CornerRadius(size.height / 2), alpha = highlight.value)
    }.clickable(enabled = edit.free, role = Role.Button) { edit.tap(index) }.semantics {
        contentDescription = "工具栏位置 " + (index + 1) + "，" + label
        selected = active
        if (edit.free) customActions = buildList {
            if (index > 0) add(CustomAccessibilityAction("前移") { edit.move(index, index - 1) })
            if (index < edit.fit.cells.lastIndex) add(CustomAccessibilityAction("后移") { edit.move(index, index + 1) })
            if (removable) add(CustomAccessibilityAction("移除") { edit.remove(index); true })
        }
    }
}

/** One interactive preview. Both tap and drag use the same insertion, swap
 * and replacement functions. There is no separate list of named positions. */
@Composable
internal fun DockWorkspace(
    draft: Toolbar, rail: ToolbarFit, commands: CommandContext, actions: BrowserActions, online: Boolean,
    byId: Map<String, ExtensionShortcut>, saving: Boolean, arrival: ToolArrival?, arrived: (ToolArrival) -> Unit,
    fit: (Toolbar) -> ToolbarFit, commit: (Toolbar, Int) -> Unit, bind: (BrowserCommand) -> Unit,
    header: @Composable (busy: Boolean) -> Unit, managePins: (() -> Unit)?,
) {
    val scroll = rememberScrollState()
    val drag = remember(draft, rail, byId.keys) { DockDrag(draft, rail) }
    var selected by remember(drag) { mutableIntStateOf(-1) }
    var incoming by remember(drag) { mutableStateOf<MenuEntry?>(null) }
    val tablet = rail.tabletBar != null
    val layout = requireNotNull(rail.dock)
    val cells = rail.cells + rail.hidden
    val chosen = cells.getOrNull(selected)
    val empty = if (selected < 0 && incoming == null) rail.order.indexOf(null) else -1
    val hole = chosen?.takeIf { it.entry == null } ?: rail.cells.getOrNull(empty)
    val replace = chosen?.takeIf { it.command !in Toolbar.anchors } ?: hole
    val free = !saving && drag.lifted == null
    val preview = drag.result ?: draft
    val shown = remember(rail, preview) { if (preview == draft) rail else fit(preview) }
    fun accept(next: Toolbar?, focus: Int = -1): Boolean {
        if (saving || next == null || next == draft) return false
        selected = -1
        incoming = null
        commit(next, focus)
        return true
    }
    fun remove(index: Int) {
        val cell = cells.getOrNull(index) ?: return
        val drop = if (cell.entry == null) DockDrop.CLOSE_GAP else DockDrop.REPLACE
        accept(rail.dockEdit(draft, null, cell.position, drop))
    }
    fun pick(index: Int) {
        val cell = cells.getOrNull(index) ?: return
        val pending = incoming
        if (pending == null) selected = if (index == selected) -1 else index
        else if (cell.command !in Toolbar.anchors) {
            accept(rail.dockEdit(draft, pending, cell.position, DockDrop.REPLACE))
        }
    }
    // A reference to a local function compares equal across recompositions.
    // The palette must see the current gap and selection after an async save.
    val place: (MenuEntry) -> Unit = place@{ entry ->
        if (!free) return@place
        if (incoming == entry) { incoming = null; return@place }
        val next = when {
            replace != null -> rail.dockEdit(draft, entry, replace.position, DockDrop.REPLACE)
            tablet && chosen?.command == BrowserCommand.ADDRESS ->
                rail.dockEdit(draft, entry, chosen.position, DockDrop.AFTER)
            else -> rail.addToDock(draft, entry)
        }
        if (!accept(next)) {
            selected = -1
            incoming = entry
        }
    }
    val edit = DockEditing(drag, shown, selected, empty, free, incoming, arrival, arrived, ::pick, ::remove) { from, to ->
        free && from in rail.cells.indices && to in rail.cells.indices && accept(rail.move(draft, from, to), to)
    }
    val commandsAvailable = remember(layout, tablet) {
        val choices = if (tablet) Toolbar.choices else DockLayout.choices
        (choices - layout.buttons.toSet()).map { MenuEntry.Tool(it) }
    }
    val extensions = remember(byId, draft.extensions, commands.mode, tablet) {
        if (tablet || commands.mode != BrowsingMode.REGULAR) emptyList()
        else (byId.keys - draft.extensions.toSet()).map { MenuEntry.Addon(it) }
    }
    val overflow = rail.hidden.mapNotNull { it.entry }
    BackHandler(drag.lifted != null || selected >= 0 || incoming != null) {
        drag.reset()
        selected = -1
        incoming = null
    }
    val track = @Composable {
        NavigationBar(commands, actions, online, preview, shown, editing = edit, managePins = managePins)
    }
    val selection = @Composable {
        val lifted = drag.lifted
        val removable = lifted?.source?.let { pos ->
            rail.cells.any { it.position == pos && it.command !in Toolbar.anchors }
        } == true
        val colors = MaterialTheme.colorScheme
        Box(Modifier.fillMaxWidth().heightIn(min = 60.dp), contentAlignment = Alignment.Center) {
            val zone = Modifier.widthIn(min = 124.dp).heightIn(min = 48.dp)
                .onGloballyPositioned { drag.removeArea = it.boundsInRoot().translate(-drag.offset) }
            if (removable) {
                Row(zone.background(if (drag.removing) colors.errorContainer else colors.surface, CircleShape)
                    .padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                    Icon(Icons.Outlined.DeleteOutline, null, tint = colors.error)
                    Text("移除", color = colors.error)
                }
            } else if (lifted != null) {
                Text(lifted.entry.label(byId), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (drag.result == null) colors.onSurfaceVariant else colors.primary)
            } else if (incoming != null || hole != null || chosen?.extension != null) {
                Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    val label = when {
                        incoming != null -> "点选要替换的图标"
                        chosen?.extension != null -> chosen.extension?.label.orEmpty()
                        else -> "选择功能填入空位"
                    }
                    Text(label, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    when {
                        incoming != null -> TextButton({ incoming = null }) { Text("取消") }
                        hole != null -> TextButton({ remove(rail.cells.indexOf(hole)) }, enabled = free) { Text("收起空位") }
                        else -> TextButton({ remove(selected) }, enabled = free,
                            modifier = Modifier.semantics { contentDescription = "移除" + label }) {
                            Text("移除", color = colors.error)
                        }
                    }
                }
            } else if (chosen?.command != null) {
                val tool = requireNotNull(chosen.command)
                BarEditorActions(tool, false, null, layout.holds[tool], !free,
                    bringIn = if (selected >= rail.cells.size && rail.cells.any { it.command !in Toolbar.anchors }) ({
                        incoming = chosen.entry
                        selected = -1
                    }) else null,
                    { bind(tool) }, { remove(selected) }, { selected = -1 })
            } else {
                Text(if (tablet) "拖到顶栏，或点选图标" else "拖到底栏，或点选图标",
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
    }
    Box(Modifier.fillMaxSize().dockInput(drag, saving, { delta ->
        if (delta > 0) scroll.canScrollBackward else scroll.canScrollForward
    }) { accept(it) }) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (tablet) track()
            header(!free)
            if (tablet) selection()
            Column(Modifier.widthIn(max = 680.dp).fillMaxWidth().weight(1f)
                .browserVerticalScroll(scroll).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (overflow.isNotEmpty() && !tablet) {
                    DockPalette("暂时收起", overflow, byId, drag, actions, incoming, free, place)
                }
                val title = when {
                    replace?.entry != null -> "替换为"
                    hole != null -> "填入空位"
                    rail.cells.size >= rail.capacity -> "替换按钮"
                    tablet && chosen?.command == BrowserCommand.ADDRESS -> "添加到地址栏"
                    else -> "添加按钮"
                }
                DockPalette(title, commandsAvailable, byId, drag, actions, incoming, free, place)
                if (tablet && overflow.isNotEmpty()) HiddenCommands(rail, selected, !free, ::pick)
                if (managePins != null) FixedExtensions(draft, rail, !free, managePins)
                if (extensions.isNotEmpty()) DockPalette("扩展", extensions, byId, drag, actions, incoming, free, place)
            }
            if (!tablet) {
                selection()
                track()
            }
        }
        drag.lifted?.let { lifted ->
            Surface(Modifier.size(52.dp).graphicsLayer {
                translationX = drag.pointer.x - size.width / 2
                translationY = drag.pointer.y - size.height * .64f
            }.clearAndSetSemantics {}, shape = CircleShape, shadowElevation = 6.dp,
                color = MaterialTheme.colorScheme.surface) {
                Box(contentAlignment = Alignment.Center) { DockGlyph(lifted.entry, actions, byId) }
            }
        }
    }
}

@Composable
private fun DockGlyph(item: MenuEntry, actions: BrowserActions, byId: Map<String, ExtensionShortcut>) {
    when (item) {
        is MenuEntry.Tool -> if (item.command == BrowserCommand.ADDRESS) Icon(Icons.Outlined.Search, null)
            else ToolbarGlyph(item.command)
        is MenuEntry.Addon -> byId[item.id]?.let { ExtensionIcon(actions, it) }
    }
}

@Composable
private fun DockPalette(
    title: String, entries: List<MenuEntry>, byId: Map<String, ExtensionShortcut>, drag: DockDrag,
    actions: BrowserActions, selected: MenuEntry?, enabled: Boolean, choose: (MenuEntry) -> Unit,
) {
    if (entries.isEmpty()) return
    SettingsGroup(title) {
        val cell = maxOf(66.dp, minimumToolWidth())
        BoxWithConstraints(Modifier.fillMaxWidth().padding(8.dp)) {
            val count = (maxWidth / cell).toInt().coerceIn(1, 6)
            Column {
                for (line in entries.chunked(count)) {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                        for (item in line) key(item) {
                            val label = item.label(byId)
                            val active = selected == item
                            val color = MaterialTheme.colorScheme
                            Column(Modifier.weight(1f).fillMaxHeight().heightIn(min = 68.dp)
                                .onGloballyPositioned { drag.palette[item] = it.boundsInRoot().translate(-drag.offset) }
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (active) color.primaryContainer else Color.Transparent)
                                .clickable(enabled = enabled, role = Role.Button) { choose(item) }
                                .semantics { this.selected = active }
                                .padding(horizontal = 2.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                CompositionLocalProvider(LocalContentColor provides if (active) color.primary else color.onSurface) {
                                    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { DockGlyph(item, actions, byId) }
                                    Text(label, style = menuCaptionStyle(), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        repeat(count - line.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}
