package silverpoetry.rainium.browser

import silverpoetry.rainium.browser.BrowserCommand.*

/** Matching page commands keep their saved grid positions while promoted. */
enum class MenuShortcut(val key: String, val label: String, val command: BrowserCommand? = null) {
    SEND("share", "分享", SHARE), INFO("site", "网站信息", SITE), PREFERENCES("settings", "设置"),
    EDIT("edit", "编辑菜单"), BOOKMARK("save", "添加书签", SAVE_BOOKMARK),
    PIN("desktop", "添加到桌面", PIN_DESKTOP), RELOAD("refresh", "刷新", REFRESH), SEARCH("find", "页内查找", FIND);

    companion object {
        const val LIMIT = 4
        val defaults = listOf(SEND, INFO, PREFERENCES)
        fun fromKey(key: String) = entries.single { it.key == key }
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
            CLOSE_TAB, OPEN_FILE, TABS, SEARCH_SETTINGS)
        const val LIMIT = 24
        val legacy = listOf(NEW_TAB, NEW_PRIVATE, HISTORY, REFRESH)
        private val beforePrint = listOf(BOOKMARKS, HISTORY, DOWNLOADS, EXTENSIONS, SAVE_BOOKMARK, REFRESH,
            DESKTOP, SHARE, FIND, TEXT_SIZE, SITE, VIDEOS, NEW_TAB, NEW_PRIVATE, HOME, CLOSE_TAB,
            PIN_HOME, FORWARD)
        private val beforeDesktop = beforePrint + listOf(PRINT, OPEN_FILE)
        val defaults = beforePrint.dropLast(1) + PIN_DESKTOP + listOf(FORWARD, PRINT, OPEN_FILE)
        fun migrate(items: List<BrowserCommand>) = when (items) {
            beforePrint, beforePrint + PRINT, beforeDesktop -> MenuPins()
            else -> MenuPins(items)
        }
        val choices = defaults + listOf(SEARCH_SETTINGS, TABS, BACK)
    }
}
