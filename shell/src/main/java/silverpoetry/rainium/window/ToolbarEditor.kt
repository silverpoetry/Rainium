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
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import silverpoetry.rainium.browser.*
import java.io.IOException

internal enum class ButtonGesture(val label: String) { HOLD("长按"), SWIPE("上滑") }

internal enum class ToolbarSection { BUTTONS, MENU, EXTENSIONS }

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
    val menu = section != ToolbarSection.BUTTONS
    val ext = section == ToolbarSection.EXTENSIONS
    val phone = initial.kind == ToolbarKind.PHONE
    val dock = !menu && window.floating
    val title = when {
        ext -> "固定扩展"
        menu -> "编辑菜单"
        dock -> "悬浮底栏"
        phone -> "手机底栏"
        else -> "平板顶栏"
    }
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
    var home by remember(section) { mutableStateOf(state.home && !ext) }
    fun fit(toolbar: Toolbar) = ToolbarFit.measure(toolbar, widthDp, choices, window.floating, window.floatingTop)
    val rail = remember(draft, widthDp, choices, window.floating, window.floatingTop) { fit(draft) }
    fun entries(toolbar: Toolbar): List<MenuEntry?> = if (menu) toolbar.visibleMenu(
        home, commands.mode, state.canBack, state.canForward, byId.keys, commands.privateVisibility)
        else fit(toolbar).order
    val slots = if (menu) entries(draft) else rail.order
    val viewport = rememberReorderViewport()
    val columns = if (menu) menuColumns(!phone) else slots.size
    var arrival by remember { mutableStateOf<ToolArrival?>(null) }
    val drag = rememberReorderSlots(slots.size, listOf(slots, columns, widthDp, home),
        viewport = viewport.takeIf { menu }, horizontalRow = !menu)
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
    fun commit(next: Toolbar, reverse: Boolean = false, focus: Int = -1) {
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
                        added >= 0 && !ext -> ToolArrival(added)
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
        if (grouped || !drag.rearrange(slots, entries(next)) { commit(next, reverse) }) commit(next, reverse)
    }
    fun updateMenu(order: List<MenuEntry>, focus: Int = -1) {
        commit(draft.withDisplayedMenu(slots.filterNotNull(), order), focus = focus)
    }
    fun move(from: Int, to: Int, keyboard: Boolean) {
        if (from !in slots.indices || to !in slots.indices || from == to) return
        val focus = if (keyboard) to else -1
        if (menu) updateMenu(slots.filterNotNull().toMutableList().apply { add(to, removeAt(from)) }, focus)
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
        if (!menu) put(index, null)
        else if (index in slots.indices && (slots.size > 1 || slots[index] is MenuEntry.Addon)) {
            updateMenu(slots.filterNotNull().toMutableList().apply { removeAt(index) })
        }
    }
    val pick: (Int) -> Unit = { index ->
        if (!locked) {
            val tool = incoming
            if (tool != null && cells.getOrNull(index)?.command == tool) incoming = null
            else if (tool != null && cells.getOrNull(index)?.command !in Toolbar.anchors) put(index, tool)
            else {
                incoming = null
                picked = if (picked == index) -1 else index
            }
        }
    }
    val editor = ToolEditing(drag, columns, menu, picked, empty, !saving, arrival,
        { if (arrival === it) arrival = null }, pick, { remove(it) }, { from, to, keyboard -> move(from, to, keyboard) })
    val available = if (menu) {
        MenuPins(MenuPins.choices).visible(home, commands.mode, state.canBack, state.canForward, commands.privateVisibility) - draft.pins.items.toSet()
    } else Toolbar.choices - draft.buttons.toSet()
    val add: (BrowserCommand) -> Unit = add@{ tool ->
        if (locked) return@add
        when {
            menu -> updateMenu(slots.filterNotNull() + MenuEntry.Tool(tool))
            target >= 0 -> put(target, tool)
            room -> commit(draft.withSlots(draft.slots + tool))
            else -> {
                picked = -1
                incoming = if (incoming == tool) null else tool
            }
        }
    }
    val base = Toolbar.initial(draft.kind)
    val reset = when {
        menu -> draft.copy(pins = base.pins, menuPositions = emptyList(), menuExtensions = emptyList(),
            hiddenMenuExtensions = emptySet())
        dock -> draft.copy(dock = DockLayout(), swipes = base.swipes)
        else -> draft.copy(buttons = base.buttons, holds = base.holds, swipes = base.swipes, gaps = emptySet(), overflow = emptySet(),
            pageButtons = emptySet())
    }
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
    val showExtensionPlacement = menu && !home && customizable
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
                    header = header, managePins = if (!phone && customizable) ({ pinDialog = true }) else null)
                return@Column
            }
            // The navigation row replaces the live top row at the same coordinates.
            if (!menu && !phone) track()
            header(locked)
            if (!menu && !phone) selection()
            if (menu) {
                MenuEditorHeader(home, selected?.label(byId), locked, selected is MenuEntry.Addon || slots.size > 1,
                    { picked = -1 }, { remove(picked) }, { home = it; picked = -1 })
            }
            Column(Modifier.fillMaxWidth().weight(1f).reorderViewport(viewport).padding(bottom = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (showExtensionPlacement && ext) Column(Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = 16.dp)) {
                    ExtensionPlacement(draft, choices, actions, locked) { commit(it) }
                }
                if (menu) {
                    Surface(Modifier.width(menuWidth(!phone, widthDp.dp)), shape = RoundedCornerShape(24.dp),
                        color = colors.surface) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                            BrowserMenuGrid(slots.filterNotNull(), columns, byId, commands, actions, editor,
                                currentContext = state.home == home)
                            if (slots.isEmpty()) Text("菜单为空时保留此入口", Modifier.padding(12.dp),
                                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                Column(Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (available.isNotEmpty()) SettingsGroup(when {
                        menu -> "添加到菜单"
                        chosen != null && chosen !in Toolbar.anchors -> "替换为"
                        target >= 0 -> "填入空位"
                        room -> "添加按钮"
                        else -> "替换按钮"
                    }) { AvailableCommands(available, !locked, incoming, add) }
                    if (!menu && rail.hidden.isNotEmpty()) HiddenCommands(rail, picked, locked, pick)
                    if (!menu && customizable) FixedExtensions(draft, rail, locked) { pinDialog = true }
                    if (showExtensionPlacement && !ext) ExtensionPlacement(draft, choices, actions, locked) { commit(it) }
                }
            }
            if (!menu && phone) {
                selection()
                track()
            }
        }
    }
    if (pinDialog) BrowserDialog({ pinDialog = false }, title = { Text("固定与排序") }, bodyScrolls = true,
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
    val ids = (choices.map { it.id } + draft.extensions + draft.menuExtensions).distinct()
    if (ids.isEmpty()) return
    val phone = draft.kind == ToolbarKind.PHONE
    Text("固定扩展", Modifier.padding(8.dp), style = MaterialTheme.typography.titleMedium)
    Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
            for (id in ids) key(id) {
                val extension = choices.firstOrNull { it.id == id }
                val pinned = id in draft.extensions
                val inMenu = id in draft.menuExtensions || (extension != null && id !in draft.hiddenMenuExtensions)
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
                    Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                        if (extension != null) ExtensionIcon(actions, extension) else ToolbarGlyph(BrowserCommand.EXTENSIONS)
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(extension?.title ?: "暂不可用的扩展", Modifier.padding(vertical = 6.dp),
                            style = MaterialTheme.typography.titleSmall, maxLines = 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CategoryChip("地址栏", pinned,
                                enabled = !saving && (pinned || (extension != null && (phone || draft.extensions.size < draft.kind.extensionLimit)))) { commit(draft.toggleExtension(id)) }
                            CategoryChip("网页菜单", inMenu,
                                enabled = !saving && (inMenu || extension != null)) {
                                commit(draft.withDefaultActions(choices.mapTo(linkedSetOf()) { it.id }).toggleMenuExtension(id))
                            }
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
