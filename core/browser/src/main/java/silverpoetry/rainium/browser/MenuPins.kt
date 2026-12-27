package silverpoetry.rainium.browser

import silverpoetry.rainium.browser.BrowserCommand.*

/** Positions stay stable when a page action is temporarily unavailable. */
data class MenuPins(val items: List<BrowserCommand> = defaults) {
    init {
        require(items.size <= LIMIT && items.distinct().size == items.size)
        require(choices.containsAll(items))
    }

    /** Remove commands that cannot exist in this context, never those that are
     * only waiting for the current load. Keep the user's order and all saved pins. */
    fun visible(home: Boolean, mode: BrowsingMode, canBack: Boolean, canForward: Boolean): List<BrowserCommand> =
        items.filter { command ->
            when {
                mode == BrowsingMode.PRIVATE && command in regularOnly -> false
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
        private val regularOnly = setOf(BOOKMARKS, HISTORY, EXTENSIONS, SAVE_BOOKMARK, PIN_HOME)
        private val global = setOf(BOOKMARKS, HISTORY, DOWNLOADS, EXTENSIONS, NEW_TAB, NEW_PRIVATE,
            CLOSE_TAB, OPEN_FILE, TABS, SEARCH_SETTINGS)
        const val LIMIT = 23
        val legacy = listOf(NEW_TAB, NEW_PRIVATE, HISTORY, REFRESH)
        private val beforePrint = listOf(BOOKMARKS, HISTORY, DOWNLOADS, EXTENSIONS, SAVE_BOOKMARK, REFRESH,
            DESKTOP, SHARE, FIND, TEXT_SIZE, SITE, VIDEOS, NEW_TAB, NEW_PRIVATE, HOME, CLOSE_TAB,
            PIN_HOME, FORWARD)
        val defaults = beforePrint + listOf(PRINT, OPEN_FILE)
        fun migrate(items: List<BrowserCommand>) = if (items == beforePrint || items == beforePrint + PRINT)
            MenuPins() else MenuPins(items)
        val choices = defaults + listOf(SEARCH_SETTINGS, TABS, BACK)
    }
}
