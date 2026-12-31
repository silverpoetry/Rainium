package silverpoetry.rainium.window

import silverpoetry.rainium.design.browserVerticalScroll
import silverpoetry.rainium.design.CategoryChip
import silverpoetry.rainium.design.BrowserDialog
import silverpoetry.rainium.design.rememberReorderSlots
import silverpoetry.rainium.design.rememberReorderViewport
import silverpoetry.rainium.design.reorderViewport
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import silverpoetry.rainium.browser.*
import java.io.IOException

internal enum class ButtonGesture(val label: String) { HOLD("长按"), SWIPE("上滑") }

internal enum class ToolbarSection { BUTTONS, MENU }

/** The complete edit source is the persisted toolbar. Projections may be
 * narrower than this window or filtered by privacy context, never a new model. */
@Composable
internal fun ToolbarEditor(
    initial: Toolbar, store: ToolbarStore, section: ToolbarSection,
    choices: List<ExtensionShortcut>, actions: BrowserActions, initialGap: Int,
    window: WindowLayout, widthDp: Int, online: Boolean,
    saved: (Toolbar) -> Unit, cancel: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val menu = section == ToolbarSection.MENU
    val phone = initial.kind == ToolbarKind.PHONE
    val dock = !menu && window.floating
    val title = if (menu) "编辑菜单" else "编辑工具栏"
    val commands = actions.context()
    val state = commands.state
    val byId = remember(choices) { choices.associateBy { it.id } }
    val undo = remember { mutableStateListOf<Toolbar>() }
    var draft by remember { mutableStateOf(initial) }
    var saving by remember { mutableStateOf(false) }
    var leave by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf(false) }
    var gap by remember { mutableIntStateOf(initialGap) }
    var shortcut by remember { mutableStateOf<Pair<BrowserCommand, ButtonGesture>?>(null) }
    var pinDialog by remember { mutableStateOf(false) }
    var home by remember(section) { mutableStateOf(false) }
    fun fit(toolbar: Toolbar) = ToolbarFit.measure(toolbar, widthDp, choices, window.floating, window.floatingTop)
    val rail = remember(draft, widthDp, choices, window.floating, window.floatingTop) { fit(draft) }
    fun project(toolbar: Toolbar) = MenuBoard.project(toolbar, home, commands.mode, state.canBack,
        state.canForward, byId.keys, commands.privateVisibility)
    val board = if (menu) remember(draft, home, commands.mode, state.canBack, state.canForward,
        byId.keys, commands.privateVisibility) { project(draft) } else null
    fun entries(toolbar: Toolbar): List<MenuEntry?> =
        if (menu) project(toolbar).slots else fit(toolbar).order
    val slots = board?.slots ?: rail.order
    val viewport = rememberReorderViewport()
    val columns = if (menu) menuColumns(!phone) else slots.size
    var arrival by remember { mutableStateOf<ToolArrival?>(null) }
    val positions: ((Int, Int) -> IntArray)? = remember(board) { board?.let { it::positions } }
    val allowed: ((Int, Int) -> Boolean)? = remember(board) {
        if (board == null) null else { from, to ->
            board.slots[from] != null && (from <= board.end || to <= board.end)
        }
    }
    val drag = rememberReorderSlots(slots.size, listOf(slots, columns, widthDp, home, board),
        viewport = viewport.takeIf { menu }, horizontalRow = !menu, positions = positions, allowed = allowed)
    val locked = saving || drag.motion.active
    // Indices span the visible row followed by any collapsed cells. A tap
    // selects a target without writing or moving any other position.
    val cells = if (menu) emptyList() else rail.cells + rail.hidden
    var picked by remember(slots, cells, home) { mutableIntStateOf(-1) }
    var incoming by remember(cells) { mutableStateOf<BrowserCommand?>(null) }
    val empty = if (menu || picked >= 0) -1 else rail.cells.indexOfFirst { it.position == gap && it.command == null }
        .takeIf { it >= 0 } ?: slots.indexOf(null)
    val selected = slots.getOrNull(picked)
    val chosen = cells.getOrNull(picked)?.command
    val target = when {
        menu -> -1
        picked >= 0 && chosen !in Toolbar.anchors -> picked
        else -> empty
    }
    val grouped = !menu && rail.dock != null
    val room = !menu && !grouped && rail.hidden.isEmpty() && draft.slots.size < draft.kind.limit &&
        draft.slots.size < rail.capacity
    fun close() {
        drag.motion.settleNow()
        if (saving) leave = true else if (draft == initial) cancel() else saved(draft)
    }
    fun commit(proposed: Toolbar, reverse: Boolean = false, focus: Int = -1, restoring: Boolean = false) {
        val next = if (restoring || reverse || menu) proposed else proposed.afterEdit(draft, dock)
        if (saving || next == draft) return
        val previous = draft
        arrival = null
        failure = false
        saving = true
        draft = next
        scope.launch {
            try {
                withContext(Dispatchers.IO) { store.write(next) }
                if (reverse) undo.removeAt(undo.lastIndex)
                else {
                    if (undo.size >= 64) undo.removeAt(0)
                    undo.add(previous)
                }
                if (leave) saved(next)
                else {
                    val before = entries(previous)
                    val after = entries(next)
                    val added = after.indexOfFirst { it != null && it !in before }
                    arrival = when {
                        focus in after.indices -> ToolArrival(focus, keyboard = true)
                        added >= 0 -> ToolArrival(added)
                        else -> null
                    }
                }
            } catch (_: IOException) {
                draft = previous
                failure = true
                leave = false
            } finally { saving = false }
        }
    }
    fun restore(next: Toolbar, reverse: Boolean = false) {
        if (drag.motion.active || saving) return
        picked = -1
        incoming = null
        if (grouped || !drag.rearrange(slots, entries(next)) { commit(next, reverse, restoring = true) }) commit(next, reverse, restoring = true)
    }
    fun place(board: MenuBoard, next: MenuBoard, focus: Int = -1) {
        picked = -1
        commit(board.applyTo(draft, next), focus = focus)
    }
    fun move(from: Int, to: Int, keyboard: Boolean) {
        if (from !in slots.indices || to !in slots.indices || from == to) return
        val focus = if (keyboard) to else -1
        if (board != null) {
            val next = board.move(from, to)
            place(board, next, if (keyboard) next.slots.indexOf(slots[from]) else -1)
        }
        else commit(rail.move(draft, from, to), focus = focus)
    }
    fun put(index: Int, button: BrowserCommand?) {
        val cell = cells.getOrNull(index) ?: return
        if (cell.command in Toolbar.anchors) return
        if (button == null) gap = cell.position
        commit(rail.place(draft, cell.position, button))
    }
    fun remove(index: Int) {
        if (locked) return
        if (board == null) put(index, null)
        else slots.getOrNull(index)?.let { item ->
            place(board, board.copy(top = board.top - item, grid = board.grid - item))
        }
    }
    val pick: (Int) -> Unit = { index ->
        if (!locked) {
            val tool = incoming
            if (board != null) {
                when {
                    picked == index -> picked = -1
                    picked >= 0 -> drag.insert(picked, index) { from, to -> move(from, to, false) }
                    index > board.end -> place(board, board.move(index, board.end))
                    slots[index] != null -> picked = index
                }
            } else if (tool != null && cells.getOrNull(index)?.command == tool) incoming = null
            else if (tool != null && cells.getOrNull(index)?.command !in Toolbar.anchors) put(index, tool)
            else {
                incoming = null
                picked = if (picked == index) -1 else index
            }
        }
    }
    val editor = ToolEditing(drag, columns, menu, picked, empty, !saving, arrival,
        { if (arrival === it) arrival = null }, pick, { remove(it) }, { from, to, keyboard -> move(from, to, keyboard) })
    val available = if (menu) emptyList() else Toolbar.choices - draft.buttons.toSet()
    val add: (BrowserCommand) -> Unit = add@{ tool ->
        if (locked) return@add
        when {
            target >= 0 -> put(target, tool)
            room -> commit(draft.withSlots(draft.slots + tool))
            else -> {
                picked = -1
                incoming = if (incoming == tool) null else tool
            }
        }
    }
    val reset = if (menu) draft.copy(menuHeader = MenuShortcut.defaults, pins = MenuPins(), menuPositions = emptyList(),
        menuExtensions = emptyList(), hiddenMenuExtensions = emptySet()) else draft.resetButtons()
    fun back() {
        when {
            incoming != null -> incoming = null
            picked >= 0 -> picked = -1
            else -> close()
        }
    }
    BackHandler { back() }
    // A resize can change the active layout while a write is in flight.
    // Complete that write for the original toolbar and return to the new settings.
    LaunchedEffect(window.kind) { if (window.kind != initial.kind) close() }
    val colors = MaterialTheme.colorScheme
    val customizable = commands.mode == BrowsingMode.REGULAR && (choices.isNotEmpty() ||
        draft.extensions.isNotEmpty() || draft.menuExtensions.isNotEmpty())
    val selection = @Composable {
        BarEditorActions(chosen, target >= 0 && chosen == null, incoming, locked,
            bringIn = if (!dock && picked >= rail.cells.size && chosen != null &&
                rail.cells.any { it.command !in Toolbar.anchors }) ({
                    incoming = chosen
                    picked = -1
                }) else null,
            bind = { gesture -> shortcut = chosen?.let { it to gesture } }, remove = { remove(picked) }, clear = { incoming = null })
    }
    val track = @Composable {
        NavigationBar(commands, actions, online, draft, rail, editing = editor, managePins = { pinDialog = true })
    }
    Surface(Modifier.fillMaxSize(), color = colors.surfaceContainerLow) {
        Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            val header: @Composable (Boolean) -> Unit = { busy ->
                EditorHeader(title, { close() }, !busy && undo.isNotEmpty(), { restore(undo.last(), true) },
                    !busy && reset != draft, { restore(reset) })
                if (failure) Text("保存失败，已恢复上一次布局", color = colors.error)
            }
            if (grouped) {
                DockWorkspace(draft, rail, commands, actions, online, byId, saving, arrival,
                    { if (arrival === it) arrival = null }, ::fit,
                    commit = { toolbar, focus -> commit(toolbar, focus = focus) }, bind = { key, gesture -> shortcut = key to gesture },
                    header = header, managePins = if (customizable) ({ pinDialog = true }) else null)
                return@Column
            }
            // The navigation row replaces the live top row at the same coordinates.
            if (!menu && !phone) track()
            header(locked)
            if (!menu && !phone) selection()
            if (menu) {
                MenuEditorHeader(home, selected?.label(byId), locked, true,
                    { picked = -1 }, { remove(picked) }, { home = it; picked = -1 })
            }
            Column(Modifier.fillMaxWidth().weight(1f).reorderViewport(viewport).padding(bottom = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (board != null) {
                    MenuWorkspace(board, editor, columns, menuWidth(!phone, widthDp.dp),
                        byId, commands, actions, state.home == home)
                } else Column(Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (available.isNotEmpty()) SettingsGroup(when {
                        chosen != null && chosen !in Toolbar.anchors -> "替换为"
                        target >= 0 -> "填入空位"
                        room -> "添加按钮"
                        else -> "替换按钮"
                    }) { AvailableCommands(available, !locked, incoming, add) }
                    if (!menu && rail.hidden.isNotEmpty()) HiddenCommands(rail, picked, locked, pick)
                    if (!menu && customizable) FixedExtensions(draft, rail, locked) { pinDialog = true }
                }
            }
            if (!menu && phone) {
                selection()
                track()
            }
        }
    }
    if (pinDialog) BrowserDialog({ pinDialog = false }, title = { Text("固定到地址栏") }, bodyScrolls = true,
        text = { Column(Modifier.browserVerticalScroll(rememberScrollState())) {
            ExtensionPlacement(draft, choices, actions, locked) { commit(it) }
        } }, confirmButton = { Action({ pinDialog = false }) { Text("返回") } })
    shortcut?.let { (button, gesture) ->
        val swipe = gesture == ButtonGesture.SWIPE
        val current = when {
            swipe -> draft.swipes
            dock -> draft.dock.holds
            else -> draft.holds
        }[button]
        fun choose(action: BrowserCommand?) {
            if (saving) return
            commit(when {
                swipe -> draft.bindSwipe(button, action)
                dock -> draft.copy(dock = draft.dock.bind(button, action))
                else -> draft.bind(button, action)
            })
            shortcut = null
        }
        BrowserDialog({ shortcut = null }, title = { Text(gesture.label + button.label) }, bodyScrolls = true, text = {
            Column(Modifier.browserVerticalScroll(rememberScrollState())) {
                if (swipe && !actions.options[Option.SWIPE_UP]) {
                    Text("上滑快捷方式已关闭，开启后生效", style = MaterialTheme.typography.bodyMedium)
                }
                TextButton({ choose(null) }, enabled = !saving) {
                    Text(if (current == null) "✓  无操作" else "无操作")
                }
                AvailableCommands(Toolbar.shortcuts - button, !saving, current, ::choose)
            }
        }, confirmButton = { Action({ shortcut = null }) { Text("返回") } })
    }
}

@Composable
private fun ExtensionPlacement(draft: Toolbar, choices: List<ExtensionShortcut>, actions: BrowserActions,
    saving: Boolean, commit: (Toolbar) -> Unit) {
    val saved = draft.extensions
    val ids = (choices.map { it.id } + saved).distinct()
    if (ids.isEmpty()) return
    val phone = draft.kind == ToolbarKind.PHONE
    Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
            for (id in ids) key(id) {
                val extension = choices.firstOrNull { it.id == id }
                val pinned = id in draft.extensions
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
                    Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                        if (extension != null) ExtensionIcon(actions, extension) else ToolbarGlyph(BrowserCommand.EXTENSIONS)
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(extension?.title ?: "暂不可用的扩展", Modifier.padding(vertical = 6.dp),
                            style = MaterialTheme.typography.titleSmall, maxLines = 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        CategoryChip(if (pinned) "已固定" else "固定到地址栏", pinned,
                            enabled = !saving && (pinned || (extension != null &&
                                (phone || draft.extensions.size < draft.kind.extensionLimit)))) {
                            commit(draft.toggleExtension(id))
                        }
                    }
                }
            }
        }
    }
}

internal fun MenuEntry.label(byId: Map<String, ExtensionShortcut>) = when (this) {
    is MenuEntry.Tool -> command.menuLabel
    is MenuEntry.Addon -> byId[id]?.label ?: "暂不可用"
}

/** No clipped Surface between the drag source and the destination. The same
 * viewport and measured slots cover the header, menu and available actions. */
@Composable
private fun MenuWorkspace(board: MenuBoard, editor: ToolEditing, columns: Int,
    width: androidx.compose.ui.unit.Dp, byId: Map<String, ExtensionShortcut>,
    commands: CommandContext, actions: BrowserActions, current: Boolean) {
    val colors = MaterialTheme.colorScheme
    val source = editor.drag.source
    val section = Modifier.width(width).background(colors.surface, RoundedCornerShape(24.dp))
        .padding(horizontal = 14.dp, vertical = 10.dp)
    Column(section.zIndex(if (source in 0..board.end) 1f else 0f)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).zIndex(if (source in 0 until board.capacity) 1f else 0f),
            verticalAlignment = Alignment.CenterVertically) {
            Text("菜单", Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.titleMedium,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            for (i in 0 until board.capacity) {
                val item = board.slots[i]
                val cell = Modifier.size(48.dp).draggableTool(editor, i, 24.dp)
                if (item != null) {
                    Box(cell.clip(CircleShape).selectableTool(editor, i, item.label(byId), true),
                        contentAlignment = Alignment.Center) { MenuGlyph(item, actions, byId) }
                } else {
                    val active = editor.drag.target == i || editor.selected >= 0
                    Box(cell.clip(CircleShape).clickable(enabled = editor.selected >= 0,
                        role = Role.Button, onClickLabel = "移到菜单顶部") { editor.tap(i) },
                        contentAlignment = Alignment.Center) {
                        Box(Modifier.size(32.dp).background(if (active) colors.secondaryContainer
                            else colors.surfaceContainer, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(androidx.compose.material.icons.Icons.Outlined.Add, "顶部空位",
                                Modifier.size(17.dp), tint = if (active) colors.primary else colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        BrowserMenuGrid(board.grid, columns, byId, commands, actions, editor,
            currentContext = current, start = board.capacity)
        Box(Modifier.fillMaxWidth().height(if (board.grid.isEmpty()) 58.dp else 12.dp)
            .draggableTool(editor, board.end, 6.dp)
            .clickable(enabled = editor.selected >= 0, onClickLabel = "移到菜单末尾") { editor.tap(board.end) },
            contentAlignment = Alignment.Center) {
            if (board.grid.isEmpty()) Text("拖到这里添加", style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant)
        }
    }
    if (board.available.isNotEmpty()) {
        Text("添加到菜单", Modifier.width(width).padding(start = 18.dp),
            color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
        Column(section.zIndex(if (source > board.end) 1f else 0f)) {
            BrowserMenuGrid(board.available, columns, byId, commands, actions, editor,
                currentContext = false, start = board.end + 1, palette = true)
        }
    }
}
