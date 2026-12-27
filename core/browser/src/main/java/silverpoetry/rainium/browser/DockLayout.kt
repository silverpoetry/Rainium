package silverpoetry.rainium.browser

import silverpoetry.rainium.browser.BrowserCommand.*

/** Zones determine spacing, never which commands the user may put there. */
enum class DockZone { NAVIGATION, PAGE, TOOLS }

/** A null action is a visible insertion point. The extension's identity stays
 * in Toolbar.extensions, separate from the position of its movable button. */
data class DockSlot(val zone: DockZone, val command: BrowserCommand? = null, val extension: Boolean = false) {
    init { require(!extension || command == null) }
}

data class DockLayout(
    val slots: List<DockSlot> = listOf(
        DockSlot(DockZone.NAVIGATION, BACK),
        DockSlot(DockZone.PAGE, ADDRESS),
        DockSlot(DockZone.PAGE, REFRESH),
        DockSlot(DockZone.TOOLS, TABS),
        DockSlot(DockZone.TOOLS, MENU),
    ),
    val holds: Map<BrowserCommand, BrowserCommand> = mapOf(BACK to HISTORY, TABS to NEW_TAB, ADDRESS to REFRESH),
    val preferred: BrowserCommand? = null,
    /** Explicitly displaced positions. They reappear when the window grows. */
    val overflow: Set<Int> = emptySet(),
) {
    val buttons = slots.mapNotNull { it.command }

    init {
        require(slots.count { !it.extension } <= LIMIT && slots.count { it.extension } <= 1)
        require(buttons.distinct() == buttons && buttons.containsAll(anchors) && choices.containsAll(buttons))
        require(slots.zipWithNext().all { (a, b) -> a.zone <= b.zone })
        require(slots.first { it.command == ADDRESS }.zone == DockZone.PAGE)
        require(holds.all { (key, value) -> key in buttons && value in Toolbar.shortcuts && key != value })
        require(preferred == null || preferred in buttons && preferred !in anchors)
        require(overflow.all { it in slots.indices && slots[it].command !in anchors })
    }

    fun bind(command: BrowserCommand, hold: BrowserCommand?) =
        copy(holds = if (hold == null) holds - command else holds + (command to hold))

    /** A pin created from the extension manager defaults to the URL's leading
     * edge, away from reload. Never manufacture an extra space in the settings or in private tabs. */
    internal fun withPin(): DockLayout {
        if (slots.any { it.extension }) return this
        val i = slots.indexOfFirst { it.command == ADDRESS }
        return copy(slots = slots.toMutableList().apply { add(i, DockSlot(DockZone.PAGE, extension = true)) },
            overflow = overflow.mapTo(mutableSetOf()) { if (it >= i) it + 1 else it })
    }

    companion object {
        const val LIMIT = 10
        val anchors = setOf(MENU, ADDRESS, TABS)
        val choices by lazy { (Toolbar.choices + listOf(DOWNLOADS, FIND, DESKTOP, TEXT_SIZE, VIDEOS, NEW_PRIVATE,
            OPEN_FILE, PRINT, PIN_HOME, PREVIOUS_TAB, NEXT_TAB)).distinct() }
    }
}
