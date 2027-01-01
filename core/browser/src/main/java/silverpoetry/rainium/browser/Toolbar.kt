package silverpoetry.rainium.browser

import silverpoetry.rainium.browser.BrowserCommand.*

/** One ordering for built-in commands and installed extension actions. */
sealed interface MenuEntry {
    data class Tool(val command: BrowserCommand) : MenuEntry
    data class Addon(val id: String) : MenuEntry
}

enum class ToolbarKind(val limit: Int, val extensionLimit: Int) { PHONE(6, 1), TABLET(9, 3) }

/** The three anchors can move, but no customization can hide the way back into the editor. */
data class Toolbar(
    val kind: ToolbarKind,
    val buttons: List<BrowserCommand>,
    val holds: Map<BrowserCommand, BrowserCommand> = emptyMap(),
    val autoHide: Boolean = true,
    val pins: MenuPins = MenuPins(),
    val extensions: List<String> = emptyList(),
    val gaps: Set<Int> = emptySet(),
    val menuExtensions: List<String> = emptyList(),
    /** Indexes in the combined grid. Older layouts appended all pinned extensions. */
    val menuPositions: List<Int> = emptyList(),
    /** Positions the user left in overflow while editing a narrow window. */
    val overflow: Set<Int> = emptySet(),
    val dock: DockLayout = DockLayout(),
    /** Tablet tools adjacent to the URL that share its capsule. Order stays in buttons. */
    val pageButtons: Set<BrowserCommand> = emptySet(),
    /** Menu actions are visible by default. Keep explicit opt-outs across disable/enable. */
    val hiddenMenuExtensions: Set<String> = emptySet(),
    // An absent key in the file means legacy defaults. An empty map is a deliberate opt-out.
    val swipes: Map<BrowserCommand, BrowserCommand> = defaultSwipes(kind),
    /** Custom button positions survive a change of placement, including when
     * they happen to match the defaults of the other placement. */
    val customized: Boolean = false,
    val menuHeader: List<MenuEntry> = MenuShortcut.defaults,
) {
    init {
        require(menuHeader.size <= MenuShortcut.LIMIT && menuHeader.distinct().size == menuHeader.size)
        require(menuHeader.all { when (it) {
            is MenuEntry.Tool -> it.command in MenuPins.choices
            is MenuEntry.Addon -> it.id in menuExtensions
        } })
        val limit = if (customized) DockLayout.LIMIT else kind.limit
        require(extensions.size <= ToolbarKind.TABLET.extensionLimit && extensions.distinct().size == extensions.size)
        require(extensions.all { id -> id.length == 32 && id.all { it in 'a'..'p' } })
        require(menuPositions.isEmpty() || menuPositions.size == menuExtensions.size &&
            menuPositions.zipWithNext().all { (left, right) -> left < right } &&
            menuPositions.all { it in 0 until pins.items.size + menuExtensions.size })
        require(menuExtensions.distinct() == menuExtensions && menuExtensions.none { it in hiddenMenuExtensions })
        require(hiddenMenuExtensions.all { it.length == 32 && it.all { c -> c in 'a'..'p' } })
        require(menuExtensions.all { it.length == 32 && it.all { c -> c in 'a'..'p' } })
        require(buttons.size + gaps.size <= limit && gaps.all { it in 0 until buttons.size + gaps.size })
        require(overflow.all { it in 0 until buttons.size + gaps.size })
        require(buttons.size <= limit && buttons.distinct().size == buttons.size)
        require(buttons.containsAll(anchors) && (if (customized) DockLayout.choices else choices).containsAll(buttons))
        require(pageButtons.isEmpty() || (customized || kind == ToolbarKind.TABLET) && ADDRESS !in pageButtons && buttons.containsAll(pageButtons))
        require(holds.all { (key, action) -> key in buttons && action in shortcuts && action != key })
        require(swipes.all { (button, action) -> button in DockLayout.choices && action in shortcuts && action != button })
    }

    val slots: List<BrowserCommand?> get() {
        val commands = buttons.iterator()
        return List(buttons.size + gaps.size) { if (it in gaps) null else commands.next() }
    }

    /** Old tablet editors left placeholders in the saved sequence. Overflow
     * is indexed by slot, so collapse it with the same permutation. */
    fun compactTablet(): Toolbar {
        if (kind != ToolbarKind.TABLET || gaps.isEmpty()) return this
        val compact = slots.withIndex().filter { it.value != null }
        return copy(gaps = emptySet(), overflow = compact.indices.filterTo(mutableSetOf()) { compact[it].index in overflow })
    }

    /** Project the single tablet order into the same regions the drag editor uses. */
    internal fun tabletDock(): DockLayout {
        val row = slots
        val address = row.indexOf(ADDRESS)
        val start = (address - 1 downTo 0).firstOrNull { row[it] !in pageButtons } ?: -1
        val end = (address + 1 until row.size).firstOrNull { row[it] !in pageButtons } ?: row.size
        return DockLayout(row.mapIndexed { i, command ->
            DockSlot(when {
                i <= start -> DockZone.NAVIGATION
                i >= end -> DockZone.TOOLS
                else -> DockZone.PAGE
            }, command)
        }, holds, overflow = overflow.filterTo(mutableSetOf()) { row[it] !in anchors })
    }

    fun withSlots(next: List<BrowserCommand?>): Toolbar {
        val taps = next.filterNotNull()
        return copy(buttons = taps, overflow = overflow.filterTo(mutableSetOf()) { it in next.indices },
            gaps = next.indices.filter { next[it] == null }.toSet(),
            holds = holds.filterKeys { it in taps }, pageButtons = pageButtons.intersect(taps.toSet()))
    }

    fun move(button: BrowserCommand, delta: Int): Toolbar {
        val index = buttons.indexOf(button)
        require(index >= 0 && index + delta in buttons.indices)
        return copy(buttons = buttons.toMutableList().apply { add(index + delta, removeAt(index)) })
    }

    fun toggle(button: BrowserCommand): Toolbar {
        require(button !in anchors)
        if (button in buttons) return copy(buttons = buttons - button, holds = holds - button, overflow = emptySet(),
            pageButtons = pageButtons - button)
        return copy(buttons = buttons + button)
    }

    /** Reset order only. Keep custom keys, their holds, pins, and the user's scroll preference. */
    fun resetOrder(): Toolbar {
        val standard = defaults(kind).buttons
        return copy(pageButtons = emptySet(), buttons = standard.filter { it in buttons } + buttons.filterNot { it in standard })
    }

    fun replace(button: BrowserCommand, replacement: BrowserCommand): Toolbar {
        require(button in buttons && button !in anchors && replacement in choices && replacement !in buttons)
        return copy(buttons = buttons.map { if (it == button) replacement else it }, holds = holds - button,
            pageButtons = if (button in pageButtons) pageButtons - button + replacement else pageButtons)
    }

    fun bindSwipe(button: BrowserCommand, action: BrowserCommand?) =
        copy(swipes = if (action == null) swipes - button else swipes + (button to action))

    fun bind(button: BrowserCommand, action: BrowserCommand?) =
        copy(holds = if (action == null) holds - button else holds + (button to action))

    val menu: List<MenuEntry> = buildList {
        pins.items.forEach { add(MenuEntry.Tool(it)) }
        menuExtensions.forEachIndexed { index, id ->
            add(menuPositions.getOrNull(index) ?: size, MenuEntry.Addon(id))
        }
    }

    fun withMenu(entries: List<MenuEntry>): Toolbar {
        val commands = entries.filterIsInstance<MenuEntry.Tool>().map { it.command }
        val addons = entries.filterIsInstance<MenuEntry.Addon>().map { it.id }
        val indices = entries.indices.filter { entries[it] is MenuEntry.Addon }
        return copy(pins = MenuPins(commands), menuExtensions = addons,
            menuHeader = menuHeader.filter { it !is MenuEntry.Addon || it.id in addons },
            hiddenMenuExtensions = (hiddenMenuExtensions + menuExtensions) - addons.toSet(),
            menuPositions = indices.takeUnless { it.firstOrNull() == commands.size }.orEmpty())
    }

    // A new installation changes the projected menu, never the address bar
    // or the saved order of unavailable items. Materialize only during editing.
    fun withDefaultActions(enabled: Set<String>): Toolbar {
        val added = enabled - hiddenMenuExtensions - menuExtensions.toSet()
        if (added.isEmpty()) return this
        val anchor = menu.indexOf(MenuEntry.Tool(DESKTOP)).takeIf { it >= 0 } ?: menu.indexOf(MenuEntry.Tool(EXTENSIONS))
        var at = if (anchor < 0) menu.size else anchor + 1
        while (menu.getOrNull(at) is MenuEntry.Addon) at++
        return withMenu(menu.toMutableList().apply { addAll(at, added.map { MenuEntry.Addon(it) }) })
    }

    fun visibleHeader(home: Boolean, mode: BrowsingMode, canBack: Boolean, canForward: Boolean,
        enabled: Set<String>, privateVisibility: PrivateVisibility = PrivateVisibility()): List<MenuEntry> {
        val buttons = MenuPins(menuHeader.filterIsInstance<MenuEntry.Tool>().map { it.command })
            .visible(home, mode, canBack, canForward, privateVisibility)
        // Old and imported layouts may have removed Settings from both zones.
        // Repair the visible projection without displacing a saved command.
        val header = menuHeader.filter {
            when (it) {
                is MenuEntry.Tool -> it.command in buttons
                is MenuEntry.Addon -> !home && it.id in enabled &&
                    (mode == BrowsingMode.REGULAR || it.id in privateVisibility.extensionIds)
            }
        }
        if (MENU_SETTINGS !in pins.items && MenuEntry.Tool(MENU_SETTINGS) !in menuHeader &&
            menuHeader.size < MenuShortcut.LIMIT) return header + MenuEntry.Tool(MENU_SETTINGS)
        return header
    }

    fun visibleMenu(home: Boolean, mode: BrowsingMode, canBack: Boolean, canForward: Boolean,
        enabled: Set<String>, privateVisibility: PrivateVisibility = PrivateVisibility()): List<MenuEntry> {
        val tools = pins.visible(home, mode, canBack, canForward, privateVisibility)
            .filter { MenuEntry.Tool(it) !in menuHeader }
        // Home keeps the Extensions tool, but there is no page to run an action on.
        // Project only commands so saved pins stay in place for the next web page.
        // The private toolbar receives only actions from the off-the-record profile.
        val repair = if (menuHeader.size == MenuShortcut.LIMIT && MENU_SETTINGS !in pins.items &&
            MenuEntry.Tool(MENU_SETTINGS) !in menuHeader) listOf(MenuEntry.Tool(MENU_SETTINGS)) else emptyList()
        if (home) return tools.map(MenuEntry::Tool) + repair
        val active = if (mode == BrowsingMode.PRIVATE) enabled intersect privateVisibility.extensionIds else enabled
        return withDefaultActions(active).menu.filter {
            when (it) {
                is MenuEntry.Tool -> it.command in tools
                is MenuEntry.Addon -> it.id in active && it !in menuHeader
            }
        } + repair
    }

    fun toggleMenuExtension(id: String): Toolbar {
        val item = MenuEntry.Addon(id)
        if (item in menu) return withMenu(menu - item)
        val index = menu.indexOf(MenuEntry.Tool(DESKTOP)).takeIf { it >= 0 } ?: menu.indexOf(MenuEntry.Tool(EXTENSIONS))
        return withMenu(menu.toMutableList().apply {
            var position = if (index >= 0) index + 1 else size
            while (getOrNull(position) is MenuEntry.Addon) position++
            add(position, item)
        })
    }

    fun toggleExtension(id: String): Toolbar = copy(extensions = when {
        id in extensions -> extensions - id
        kind == ToolbarKind.PHONE -> listOf(id) + extensions.drop(1)
        else -> extensions + id
    })

    /** Never push Back or the mandatory controls out of reach to make room for a pin. */
    fun fittedExtensions(availableDp: Int, enabled: List<ExtensionShortcut>): List<ExtensionShortcut> {
        // Removing Back must not make a pin consume the new empty cell.
        val reserved = anchors.size - 1 + if (buttons.size + gaps.size > anchors.size) 1 else 0
        val room = ((availableDp - 88) / 48 - reserved).coerceAtLeast(0)
        return extensions.mapNotNull { id -> enabled.firstOrNull { it.id == id } }.take(minOf(room, kind.extensionLimit))
    }

    /** Keep at least 88dp for the address where possible. Hide extras only for this viewport. */
    fun visible(availableDp: Int): List<BrowserCommand> =
        ToolbarFit.partition(this, availableDp).first.mapNotNull { it.command }

    companion object {
        val anchors = setOf(MENU, ADDRESS, TABS)
        val choices = listOf(BACK, FORWARD, MENU, ADDRESS, TABS, HOME, REFRESH, NEW_TAB, HISTORY,
            BOOKMARKS, SAVE_BOOKMARK, SHARE, SITE, EXTENSIONS, SEARCH_SETTINGS, PIN_DESKTOP)
        val shortcuts = choices + listOf(SHARE_QR, NEW_PRIVATE, CLOSE_TAB, NEXT_TAB, PREVIOUS_TAB, DOWNLOADS, FIND)

        fun defaultSwipes(kind: ToolbarKind) =
            if (kind == ToolbarKind.PHONE) mapOf(ADDRESS to TABS) else emptyMap()

        fun initial(kind: ToolbarKind) = defaults(kind).let { base ->
            base.copy(buttons = if (kind == ToolbarKind.PHONE) listOf(BACK, MENU, ADDRESS, TABS, HOME)
                else listOf(BACK, FORWARD, ADDRESS, HOME, TABS, MENU))
        }

        /** First launch and Reset share exactly the same defaults. */
        fun standard(kind: ToolbarKind): Toolbar {
            val bar = initial(kind)
            if (kind == ToolbarKind.TABLET) return bar
            return bar.copy(dock = bar.dock.copy(slots = bar.dock.slots.map {
                if (it.command == REFRESH) it.copy(command = HOME) else it
            }))
        }

        fun defaults(kind: ToolbarKind): Toolbar {
            val buttons = if (kind == ToolbarKind.PHONE) listOf(BACK, FORWARD, MENU, ADDRESS, TABS, HOME)
                else listOf(BACK, FORWARD, REFRESH, HOME, ADDRESS, TABS, MENU)
            return Toolbar(kind, buttons, mapOf(TABS to NEW_TAB, ADDRESS to SITE))
        }
    }
}

interface ToolbarStore {
    fun read(kind: ToolbarKind): Toolbar
    fun write(toolbar: Toolbar)
}
