package silverpoetry.rainium.browser

import silverpoetry.rainium.browser.BrowserCommand.*

/** Both zones refer to the same tools and extension IDs. Legacy header keys
 * predate the toolbar keys ("desktop" used to mean "add to desktop"). */
object MenuShortcut {
    const val LIMIT = 4
    val defaults = listOf(SITE, SHARE, MENU_SETTINGS).map(MenuEntry::Tool)
    fun key(entry: MenuEntry) = when (entry) {
        is MenuEntry.Tool -> "tool:" + entry.command.key
        is MenuEntry.Addon -> "addon:" + entry.id
    }

    fun decode(keys: List<String>): List<MenuEntry> {
        if (keys == listOf("share", "site", "settings")) return defaults
        return keys.map { key ->
            when {
                key.startsWith("addon:") -> MenuEntry.Addon(key.removePrefix("addon:"))
                key.startsWith("tool:") -> MenuEntry.Tool(requireNotNull(BrowserCommand.fromKey(key.drop(5))))
                else -> MenuEntry.Tool(when (key) {
                    "settings" -> MENU_SETTINGS
                    "edit" -> EDIT_MENU
                    "save" -> SAVE_BOOKMARK
                    "desktop" -> PIN_DESKTOP
                    else -> requireNotNull(BrowserCommand.fromKey(key))
                })
            }
        }
    }
}

/** Positions stay stable when a page action is temporarily unavailable. */
data class MenuPins(val items: List<BrowserCommand> = defaults) {
    init {
        require(items.size <= LIMIT && items.distinct().size == items.size)
        require(choices.containsAll(items))
    }

    /** Remove commands that cannot exist in this context, never those that are
     * only waiting for the current load. Keep the user's order and all saved pins. */
    fun visible(home: Boolean, mode: BrowsingMode, canBack: Boolean, canForward: Boolean,
        privateVisibility: PrivateVisibility = PrivateVisibility()): List<BrowserCommand> =
        items.filter { command ->
            when {
                mode == BrowsingMode.PRIVATE && !privateVisibility.permits(command) -> false
                !home -> true
                command == FORWARD -> canForward
                command == BACK -> canBack
                else -> command in global
            }
        }

    fun toggle(command: BrowserCommand) =
        MenuPins(if (command in items) items - command else items + command)

    fun move(command: BrowserCommand, delta: Int): MenuPins {
        val from = items.indexOf(command)
        require(from >= 0 && from + delta in items.indices)
        return MenuPins(items.toMutableList().apply { add(from + delta, removeAt(from)) })
    }

    companion object {
        private val global = setOf(BOOKMARKS, HISTORY, DOWNLOADS, EXTENSIONS, NEW_TAB, NEW_PRIVATE,
            CLOSE_TAB, OPEN_FILE, TABS, SEARCH_SETTINGS, MENU_SETTINGS, EDIT_MENU)
        val LIMIT get() = choices.size
        val legacy = listOf(NEW_TAB, NEW_PRIVATE, HISTORY, REFRESH)
        private val beforePrint = listOf(BOOKMARKS, HISTORY, DOWNLOADS, EXTENSIONS, SAVE_BOOKMARK, REFRESH,
            DESKTOP, SHARE, FIND, TEXT_SIZE, SITE, VIDEOS, NEW_TAB, NEW_PRIVATE, HOME, CLOSE_TAB,
            PIN_HOME, FORWARD)
        private val beforeDesktop = beforePrint + listOf(PRINT, OPEN_FILE)
        private val beforeZones = beforePrint.dropLast(1) + PIN_DESKTOP + listOf(FORWARD, PRINT, OPEN_FILE)
        val defaults = listOf(BOOKMARKS, HISTORY, DOWNLOADS, EXTENSIONS, DESKTOP, SAVE_BOOKMARK,
            REFRESH, FIND, TEXT_SIZE, PIN_HOME, FORWARD, VIDEOS, SITE, SHARE)
        fun migrate(items: List<BrowserCommand>) = when (items) {
            beforePrint, beforePrint + PRINT, beforeDesktop, beforeZones -> MenuPins()
            else -> MenuPins(items)
        }
        val choices = defaults + listOf(PIN_DESKTOP, SHARE_QR, NEW_TAB, NEW_PRIVATE, HOME, CLOSE_TAB,
            PRINT, OPEN_FILE, SEARCH_SETTINGS, TABS, BACK, MENU_SETTINGS, EDIT_MENU)
    }
}
