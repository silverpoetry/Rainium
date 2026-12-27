package silverpoetry.rainium.browser

import silverpoetry.rainium.browser.BrowserCommand.*

enum class DockDrop { BEFORE, AFTER, REPLACE, CLOSE_GAP }

/** Resolve a tap, drag or keyboard move against the same immutable fit. An
 * insertion uses an edge of the destination GROUP, never a command whitelist.
 * During a gesture this returns a preview and does not change the stored bar. */
fun ToolbarFit.dockEdit(
    toolbar: Toolbar,
    item: MenuEntry?,
    position: Int,
    drop: DockDrop,
    source: Int? = null,
    zone: DockZone? = null,
): Toolbar? {
    val layout = dock ?: return null
    val tablet = toolbar.kind == ToolbarKind.TABLET
    if (tablet) {
        if (toolbar.tabletDock() != layout || item is MenuEntry.Addon) return null
    } else if (toolbar.dock != layout && toolbar.dock.withPin() != layout) return null
    val all = cells + hidden
    val destination = all.firstOrNull { it.position == position } ?: return null
    val from = source ?: item?.let { key -> all.firstOrNull { it.entry == key }?.position }
    if (from != null && all.none { it.position == from && it.entry == item }) return null
    val tool = (item as? MenuEntry.Tool)?.command
    if (tool != null && tool !in (if (tablet) Toolbar.choices else DockLayout.choices)) return null
    val addon = (item as? MenuEntry.Addon)?.id
    if (addon != null && (addon.length != 32 || addon.any { it !in 'a'..'p' })) return null
    if (from == position) return toolbar
    val region = zone ?: requireNotNull(destination.zone)
    val next = layout.slots.withIndex().toMutableList()
    val old = next[position].value
    val hiddenSlots = hidden.mapTo(mutableSetOf()) { it.position }
    var pins = toolbar.extensions
    if (addon != null && from == null) {
        // The phone stores one pin. A second pin must explicitly replace it.
        if (pins.isNotEmpty() && !old.extension) return null
        pins = listOf(addon)
    }
    when (drop) {
        DockDrop.CLOSE_GAP -> {
            if (from != null || item != null || destination.entry != null) return null
            next.removeAt(position)
        }
        DockDrop.REPLACE -> {
            if (old.command in DockLayout.anchors || tool in DockLayout.anchors) return null
            if (tablet && item == null) {
                next.removeAt(position)
            } else {
                if (from != null) {
                    val previous = next[from].value
                    next[from] = IndexedValue(from, old.copy(zone = previous.zone))
                } else if (old.extension && addon == null) pins = emptyList()
                next[position] = IndexedValue(position, DockSlot(old.zone, tool, addon != null))
            }
        }
        DockDrop.BEFORE, DockDrop.AFTER -> {
            if (from == null && (item == null || cells.size >= capacity)) return null
            val insert = if (from == null) IndexedValue(-1, DockSlot(region, tool, addon != null))
            else IndexedValue(from, next.removeAt(from).value.copy(zone = region))
            val dest = next.indexOfFirst { it.index == position }
            next.add(dest + if (drop == DockDrop.AFTER) 1 else 0, insert)
        }
    }
    if (addon != null && from == null) {
        // A disabled or previously unpinned extension may have retained a location.
        next.removeAll { it.value.extension && it.index != (if (drop == DockDrop.REPLACE) position else -1) }
    }
    val center = next.indexOfFirst { it.value.command == ADDRESS }
    if (center < 0) return null
    // Moving the address carries the capsule boundary with it. An empty side
    // disappears cleanly. The address itself never loses its flexible width.
    val slots = next.mapIndexed { i, indexed ->
        val slot = indexed.value
        when {
            i == center || i < center && slot.zone == DockZone.TOOLS ||
                i > center && slot.zone == DockZone.NAVIGATION -> slot.copy(zone = DockZone.PAGE)
            else -> slot
        }
    }
    if (tablet && slots.size > toolbar.kind.limit) return null
    if (slots.count { !it.extension } > DockLayout.LIMIT ||
        slots.zipWithNext().any { (a, b) -> a.zone > b.zone }) return null
    val commands = slots.mapNotNull { it.command }.toSet()
    val overflow = next.indices.filterTo(mutableSetOf()) { next[it].index in hiddenSlots }
    val result = DockLayout(slots, layout.holds.filterKeys { it in commands },
        layout.preferred?.takeIf { it in commands }, overflow)
    if (result == layout && pins == toolbar.extensions) return toolbar
    if (tablet) {
        val page = slots.filter { it.zone == DockZone.PAGE }.mapNotNull { it.command }.toSet() - ADDRESS
        return toolbar.copy(buttons = result.buttons, holds = result.holds, gaps = emptySet(),
            overflow = result.overflow, pageButtons = page)
    }
    return toolbar.copy(dock = result, extensions = pins)
}

/** A single tap adds in a predictable place. Direct drops can target any group. */
fun ToolbarFit.addToDock(toolbar: Toolbar, item: MenuEntry): Toolbar? {
    val tool = (item as? MenuEntry.Tool)?.command
    val vacant = cells.firstOrNull { it.entry == null }
    if (vacant != null) return dockEdit(toolbar, item, vacant.position, DockDrop.REPLACE)
    if (item is MenuEntry.Addon && toolbar.extensions.isNotEmpty()) return null
    val address = cells[addressIndex]
    val first = cells.first()
    return when (tool) {
        BACK, FORWARD, HOME, HISTORY, PREVIOUS_TAB, NEXT_TAB -> {
            val left = cells.lastOrNull { it.zone == DockZone.NAVIGATION }
            if (left == null || tool == BACK) dockEdit(toolbar, item, first.position, DockDrop.BEFORE, zone = DockZone.NAVIGATION)
            else dockEdit(toolbar, item, left.position, DockDrop.AFTER)
        }
        null, SITE, SEARCH_SETTINGS -> dockEdit(toolbar, item, address.position, DockDrop.BEFORE)
        REFRESH, SAVE_BOOKMARK, SHARE, EXTENSIONS, FIND, DESKTOP, VIDEOS, TEXT_SIZE ->
            dockEdit(toolbar, item, address.position, DockDrop.AFTER)
        else -> {
            val right = cells.firstOrNull { it.zone == DockZone.TOOLS }
            if (right == null) dockEdit(toolbar, item, cells.last().position, DockDrop.AFTER, zone = DockZone.TOOLS)
            else dockEdit(toolbar, item, right.position, DockDrop.BEFORE)
        }
    }
}
