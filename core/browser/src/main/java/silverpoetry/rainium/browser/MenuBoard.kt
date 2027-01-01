package silverpoetry.rainium.browser

import silverpoetry.rainium.browser.MenuEntry.Addon
import silverpoetry.rainium.browser.MenuEntry.Tool

/** One edit surface. A hidden home/private/disabled item keeps its saved place. */
data class MenuBoard(
    val top: List<MenuEntry>, val grid: List<MenuEntry>, val available: List<MenuEntry>,
    val capacity: Int,
) {
    val first = capacity - top.size
    val end = capacity + grid.size
    // Empty targets allow inserting into an empty row and appending to a partial row.
    val slots: List<MenuEntry?> = List(first) { null } + top + grid + null + available

    fun removable(item: MenuEntry?) = item != null && item != Tool(BrowserCommand.MENU_SETTINGS)

    fun move(from: Int, to: Int): MenuBoard {
        val item = slots.getOrNull(from) ?: return this
        if (to !in slots.indices || from == to || (from > end && to > end)) return this
        if (!removable(item) && to > end) return this
        val row = top.toMutableList()
        val body = grid.toMutableList()
        val pool = available.toMutableList()
        row.remove(item)
        body.remove(item)
        pool.remove(item)
        when {
            to < capacity -> {
                val index = (to - first).coerceIn(0, row.size)
                if (row.size < capacity) row.add(index, item)
                else {
                    val displaced = row.set(index, item)
                    if (from > end && !removable(displaced)) return this
                    if (from > end) pool.add(from - end - 1, displaced)
                    else body.add(from - capacity, displaced)
                }
            }
            to <= end -> body.add(minOf(to - capacity, body.size), item)
            else -> pool.add(to - end - 1, item)
        }
        return copy(top = row, grid = body, available = pool)
    }

    /** Map the preview into the original measured rows until the user lets go. */
    fun positions(from: Int, to: Int): IntArray {
        val next = move(from, to)
        val index = buildMap {
            next.top.forEachIndexed { i, entry -> put(entry, next.first + i) }
            next.grid.forEachIndexed { i, entry -> put(entry, capacity + i) }
            next.available.forEachIndexed { i, entry -> put(entry, minOf(end + 1 + i, slots.lastIndex)) }
        }
        return IntArray(slots.size) { index[slots[it]] ?: it }
    }

    fun applyTo(bar: Toolbar, next: MenuBoard): Toolbar {
        if (next == this || Tool(BrowserCommand.MENU_SETTINGS) !in next.top + next.grid) return bar
        fun replace(source: List<MenuEntry>, before: List<MenuEntry>, after: List<MenuEntry>): List<MenuEntry> {
            val changed = before.toSet()
            val order = after.iterator()
            return buildList {
                for (entry in source) when {
                    entry !in changed -> add(entry)
                    order.hasNext() -> add(order.next())
                }
                order.forEach { add(it) }
            }
        }
        val header = replace(bar.menuHeader, top, next.top)
        val layout = bar.withDefaultActions((top + grid).filterIsInstance<Addon>().mapTo(linkedSetOf()) { it.id })
        // Lifted entries leave their old slot. Reinsertions use the actual drop index.
        val entries = replace(layout.menu - top.toSet(), grid, next.grid)
        return layout.withMenu(entries + next.top).copy(menuHeader = header)
    }

    companion object {
        fun project(bar: Toolbar, home: Boolean, mode: BrowsingMode, canBack: Boolean, canForward: Boolean,
            enabled: Set<String>, privacy: PrivateVisibility): MenuBoard {
            val row = bar.visibleHeader(home, mode, canBack, canForward, enabled, privacy)
            val grid = bar.visibleMenu(home, mode, canBack, canForward, enabled, privacy)
            val options = MenuPins(MenuPins.choices).visible(home, mode, canBack, canForward, privacy)
                .map { Tool(it) } + if (home) emptyList() else enabled.filter {
                    mode == BrowsingMode.REGULAR || it in privacy.extensionIds
                }.map(::Addon)
            return MenuBoard(row, grid, options - (row + grid).toSet(),
                MenuShortcut.LIMIT - bar.menuHeader.count { it !in row })
        }
    }
}
