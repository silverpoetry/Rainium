package silverpoetry.rainium.browser

import silverpoetry.rainium.browser.BrowserCommand.ADDRESS

/** A placement is a view of one saved layout. Only untouched buttons use a
 * different template at the other edge. Menu, pins and scrolling are shared. */
fun Toolbar.forPlacement(target: ToolbarKind): Toolbar = when {
    kind == target -> this
    customized -> copy(kind = target)
    else -> resetButtons(target)
}

fun Toolbar.resetButtons(target: ToolbarKind = kind): Toolbar = Toolbar.standard(target).copy(
    menuHeader = menuHeader, pins = pins, extensions = extensions, menuExtensions = menuExtensions,
    menuPositions = menuPositions, hiddenMenuExtensions = hiddenMenuExtensions, autoHide = autoHide,
)

fun Toolbar.placements() = ToolbarKind.entries.associateWith(::forPlacement)

/** Translate the edited, unfiltered sequence, never the buttons that fit on
 * screen. The dock has a movable extension slot and optional insertion gaps.
 * The top row places pins beside the URL and hides those gaps. */
fun Toolbar.afterEdit(previous: Toolbar, floatingBottom: Boolean): Toolbar {
    if (dock == previous.dock && buttons == previous.buttons && holds == previous.holds &&
        gaps == previous.gaps && overflow == previous.overflow && pageButtons == previous.pageButtons &&
        swipes == previous.swipes) return this
    if (floatingBottom) {
        val cells = dock.slots.withIndex().filter { it.value.command != null }
        val page = cells.filter { it.value.zone == DockZone.PAGE }.mapNotNull { it.value.command }.toSet()
        return copy(customized = true, buttons = dock.buttons, holds = dock.holds,
            pageButtons = page - ADDRESS, gaps = emptySet(),
            overflow = cells.indices.filterTo(mutableSetOf()) { cells[it].index in dock.overflow })
    }
    val layout = tabletDock()
    val next = if (dock.slots.none { it.extension }) layout else {
        // Keep the movable pin relative to its neighbouring command.
        val index = dock.slots.indexOfFirst { it.extension }
        val anchor = dock.slots.drop(index + 1).firstOrNull { it.command in buttons }?.command
        val at = layout.slots.indexOfFirst { anchor != null && it.command == anchor }
            .takeIf { it >= 0 } ?: layout.slots.size
        val zone = dock.slots[index].zone.coerceIn(
            layout.slots.getOrNull(at - 1)?.zone ?: DockZone.NAVIGATION,
            layout.slots.getOrNull(at)?.zone ?: DockZone.TOOLS)
        layout.copy(slots = layout.slots.toMutableList().apply { add(at, DockSlot(zone, extension = true)) },
            overflow = layout.overflow.mapTo(mutableSetOf()) { if (it >= at) it + 1 else it })
    }
    return copy(customized = true, dock = next)
}

/** Previous releases kept two independent files. Prefer an actual button
 * edit to a file changed only by the menu, then prefer the newer edit. */
fun sharedToolbar(newestFirst: List<Toolbar>): Toolbar {
    val latest = newestFirst.firstOrNull() ?: return Toolbar.standard(ToolbarKind.PHONE)
    val edited = newestFirst.firstOrNull { it.customized }
    val source = edited ?: latest
    val menu = newestFirst.firstOrNull { it.pins != MenuPins() || it.menuHeader != MenuShortcut.defaults || it.menuExtensions.isNotEmpty() ||
        it.hiddenMenuExtensions.isNotEmpty() } ?: latest
    return source.copy(autoHide = latest.autoHide, pins = menu.pins, menuHeader = menu.menuHeader, menuPositions = menu.menuPositions,
        menuExtensions = menu.menuExtensions, hiddenMenuExtensions = menu.hiddenMenuExtensions,
        extensions = newestFirst.flatMap { it.extensions }.distinct().take(ToolbarKind.TABLET.extensionLimit))
}

fun Toolbar.fromLegacyLayout(): Toolbar {
    val base = Toolbar.standard(kind)
    val bottom = kind == ToolbarKind.PHONE && dock != base.dock && dock != DockLayout()
    val flat = buttons != base.buttons || holds != base.holds || pageButtons.isNotEmpty() ||
        overflow.isNotEmpty() || gaps.isNotEmpty()
    if (!bottom && !flat && swipes == base.swipes) return resetButtons()
    return afterEdit(base, bottom || kind == ToolbarKind.PHONE && !flat)
}
