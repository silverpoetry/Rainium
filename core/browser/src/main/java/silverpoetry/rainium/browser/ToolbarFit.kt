package silverpoetry.rainium.browser

import silverpoetry.rainium.browser.BrowserCommand.*

/** A view of saved positions, not another toolbar. Only the positions visible
 * at the current width participate in a move. Widening restores every extra. */
data class ToolbarFit private constructor(
    val cells: List<Cell>,
    val hidden: List<Cell>,
    val pinned: List<ExtensionShortcut>,
    val floating: Boolean,
    val outerDp: Int,
    val gapDp: Int = 0,
    val dock: DockLayout? = null,
    val capacity: Int = cells.size,
    val tabletBar: TabletBar? = null,
    /** Usable width after grouping, fixed controls and pinned extensions. */
    val addressDp: Int,
) {
    data class Cell(val position: Int, val command: BrowserCommand?, val zone: DockZone? = null,
        val extension: ExtensionShortcut? = null) {
        val entry: MenuEntry? get() = command?.let(MenuEntry::Tool) ?: extension?.let { MenuEntry.Addon(it.id) }
    }
    val navigationCount get() = cells.count { it.zone == DockZone.NAVIGATION }
    val toolCount get() = cells.count { it.zone == DockZone.TOOLS }
    val addressIndex get() = cells.indexOfFirst { it.command == ADDRESS }
    val order get() = cells.map { it.entry }

    fun move(toolbar: Toolbar, from: Int, to: Int): Toolbar {
        require(from in cells.indices && to in cells.indices)
        if (dock != null) {
            if (from == to) return toolbar
            return dockEdit(toolbar, cells[from].entry, cells[to].position,
                if (from < to) DockDrop.AFTER else DockDrop.BEFORE, source = cells[from].position) ?: toolbar
        }
        val moved = cells.map { it.command }.toMutableList()
        moved.add(to, moved.removeAt(from))
        val next = toolbar.slots.toMutableList()
        cells.forEachIndexed { index, cell -> next[cell.position] = moved[index] }
        return keepVisible(toolbar.withSlots(next)).compactTablet()
    }

    /** Replace a visible or collapsed button. Choosing an existing command
     * swaps the two cells, keeping both actions and their long press bindings. */
    fun place(toolbar: Toolbar, position: Int, command: BrowserCommand?): Toolbar {
        if (dock != null) {
            require(dock.slots[position].command !in DockLayout.anchors && command !in DockLayout.anchors)
            return dockEdit(toolbar, command?.let(MenuEntry::Tool), position, DockDrop.REPLACE) ?: toolbar
        }
        val next = toolbar.slots.toMutableList()
        val previous = next[position]
        require(previous !in Toolbar.anchors && command !in Toolbar.anchors)
        if (previous == command) return toolbar
        val source = if (command == null) -1 else next.indexOf(command)
        if (source >= 0) next[source] = previous
        next[position] = command
        return keepVisible(toolbar.withSlots(next)).compactTablet()
    }

    private fun keepVisible(toolbar: Toolbar): Toolbar {
        if (hidden.isEmpty()) return toolbar
        val positions = hidden.mapTo(mutableSetOf()) { it.position }
        // Persist an override only where the normal fit would make a just-
        // edited cell disappear. Existing layouts keep their original fit.
        val normal = partition(toolbar, 88 + (cells.size - 1) * 48).second
        return if (normal.map { it.position } == hidden.map { it.position }) toolbar
            else toolbar.copy(overflow = positions)
    }

    companion object {
        const val MAX_FLOATING_DP = 600
        const val GAP_DP = 6

        fun measure(bar: Toolbar, availableDp: Int, choices: List<ExtensionShortcut>, floating: Boolean,
            floatingTop: Boolean = false): ToolbarFit {
            if (bar.kind == ToolbarKind.PHONE && floating) return measureDock(bar, availableDp, choices)
            val side = if (bar.kind == ToolbarKind.TABLET) 10 else 4
            val inner = availableDp - 2 * side
            val grouped = bar.kind == ToolbarKind.TABLET && floatingTop
            val space = inner - if (grouped) 2 * TabletBar.GAP else 0
            val extensions = bar.fittedExtensions(space, choices)
            val room = space - extensions.size * 48
            val layout = if (grouped) bar.tabletDock() else null
            val (shown, overflow) = partition(bar, room, layout)
            val tablet = if (grouped) TabletBar.place(inner, shown, extensions.size) else null
            return ToolbarFit(shown, overflow, extensions, false, side, dock = layout,
                capacity = capacity(room).coerceAtMost(bar.kind.limit), tabletBar = tablet,
                addressDp = tablet?.hostWidth ?: (room - (shown.size - 1) * 48))
        }

        private fun measureDock(bar: Toolbar, availableDp: Int, choices: List<ExtensionShortcut>): ToolbarFit {
            val width = minOf(availableDp, MAX_FLOATING_DP)
            val side = when {
                width < 256 -> 0
                width < 320 -> 6
                else -> 10
            }
            val gap = if (width < 280) 4 else GAP_DP
            val inner = width - 2 * (side + gap)
            val pin = bar.extensions.firstNotNullOfOrNull { id -> choices.firstOrNull { it.id == id } }
            val layout = if (pin == null) bar.dock else bar.dock.withPin()
            val minHost = if (width < 360) 88 else 102
            val capacity = (1 + (inner - minHost) / 48).coerceIn(DockLayout.anchors.size, DockLayout.LIMIT)
            val all = layout.slots.mapIndexedNotNull { i, slot ->
                if (slot.extension && pin == null) null
                else Cell(i, slot.command, slot.zone, pin.takeIf { slot.extension })
            }
            val keep = all.sortedBy { cell ->
                when {
                    cell.command in DockLayout.anchors -> 0
                    cell.position in layout.overflow -> 9
                    cell.extension != null -> 1
                    layout.preferred != null && cell.command == layout.preferred -> 2
                    cell.command == BACK -> 3
                    cell.command == null -> 4
                    cell.zone == DockZone.PAGE -> 5
                    cell.zone == DockZone.NAVIGATION -> 6
                    else -> 7
                }
            }.take(capacity).mapTo(mutableSetOf()) { it.position }
            val (shown, overflow) = all.partition { it.position in keep }
            return ToolbarFit(shown, overflow, shown.mapNotNull { it.extension }, true, side, gap, layout, capacity,
                addressDp = inner - (shown.size - 1) * 48)
        }

        private fun capacity(room: Int) = (1 + (room - 88) / 48).coerceAtLeast(Toolbar.anchors.size)

        internal fun partition(bar: Toolbar, buttonSpaceDp: Int, layout: DockLayout? = null): Pair<List<Cell>, List<Cell>> {
            val capacity = capacity(buttonSpaceDp)
            val slots = bar.slots.mapIndexed { i, entry -> Cell(i, entry, layout?.slots?.get(i)?.zone) }
            return if (slots.size <= capacity) slots to emptyList() else {
                val priority = if (bar.kind == ToolbarKind.TABLET && !bar.customized)
                    listOf(BACK, FORWARD, HOME, REFRESH, null) else listOf(BACK, null, HOME, REFRESH, FORWARD)
                val indices = slots.sortedBy { cell ->
                    val rank = priority.indexOf(cell.command).takeIf { it >= 0 } ?: priority.size
                    when {
                        cell.command in Toolbar.anchors -> -1
                        cell.position in bar.overflow -> rank + priority.size + 1
                        else -> rank
                    }
                }.take(capacity).mapTo(mutableSetOf()) { it.position }
                slots.partition { it.position in indices }
            }
        }
    }
}

/** A home edit only reorders home actions. Commands hidden by page state,
 * privacy or a missing extension keep their places in the persistent menu. */
fun Toolbar.withDisplayedMenu(before: List<MenuEntry>, after: List<MenuEntry>): Toolbar {
    require(before.distinct() == before && after.distinct() == after)
    val visible = before.filterIsInstance<MenuEntry.Addon>().mapTo(linkedSetOf()) { it.id }
    val layout = withDefaultActions(visible)
    require(layout.menu.filter { it in before } == before)
    val existing = after.filter { it in before }.iterator()
    val next = buildList {
        for (item in layout.menu) when {
            item !in before -> add(item)
            item in after -> add(existing.next())
        }
        addAll(after.filterNot { it in before })
    }
    return layout.withMenu(next)
}
