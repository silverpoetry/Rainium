package silverpoetry.rainium.browser

/** Persist the key, never the enum name, ordinal or translated label. */
enum class BrowserCommand(val key: String) {
    BACK("back"), FORWARD("forward"), HOME("home"), ADDRESS("address"),
    HOME_SEARCH("home-search"), MENU("menu"), TABS("tabs"), NEW_TAB("new-tab"), NEW_PRIVATE("new-private"),
    CLOSE_TAB("close-tab"), NEXT_TAB("next-tab"), PREVIOUS_TAB("previous-tab"),
    REFRESH("refresh"), STOP("stop"), HISTORY("history"), SITE("site"),
    BOOKMARKS("bookmarks"), SAVE_BOOKMARK("save-bookmark"),
    EXTENSIONS("extensions"), SHARE("share"), PRINT("print"), OPEN_FILE("open-file"),
    DOWNLOADS("downloads"), DESKTOP("desktop"), FIND("find"), TEXT_SIZE("text-size"),
    VIDEOS("videos"), PIN_HOME("pin-home"), PIN_DESKTOP("pin-desktop"),
    MENU_SETTINGS("menu-settings"), EDIT_MENU("edit-menu"), SHARE_QR("share-qr"),
    SEARCH_SETTINGS("search-settings"), DIAGNOSTICS("diagnostics");

    companion object {
        private val byKey = entries.associateBy { it.key }
        fun fromKey(key: String) = byKey[key]
        fun newTab(mode: BrowsingMode) = if (mode == BrowsingMode.PRIVATE) NEW_PRIVATE else NEW_TAB
    }
}

/** Explicit access to existing local records. Never grants recording, suggestions or edits. */
data class PrivateVisibility(
    val bookmarks: Boolean = false,
    val history: Boolean = false,
    val sites: Boolean = false,
    // Derived only from the active Chromium off-the-record toolbar, never from saved menu pins.
    val extensionIds: Set<String> = emptySet(),
) {
    fun permits(command: BrowserCommand) = when (command) {
        BrowserCommand.BOOKMARKS -> bookmarks
        BrowserCommand.HISTORY -> history
        BrowserCommand.SAVE_BOOKMARK, BrowserCommand.PIN_HOME, BrowserCommand.PIN_DESKTOP -> false
        else -> true
    }

    companion object {
        fun from(get: (BrowserOption) -> Boolean) = PrivateVisibility(
            get(BrowserOption.PRIVATE_BOOKMARKS), get(BrowserOption.PRIVATE_HISTORY), get(BrowserOption.PRIVATE_SITES))
    }
}

class CommandContext(
    val state: WindowState,
    private val policy: NavigationPolicy,
    private val hasHistory: Boolean,
    private val hasBookmarks: Boolean = false,
    val privateVisibility: PrivateVisibility = PrivateVisibility(),
) {
    val mode = state.selected?.mode ?: BrowsingMode.REGULAR
    val modeTabs by lazy(LazyThreadSafetyMode.NONE) { state.tabs.filter { it.mode == mode } }
    private val pageAllowed by lazy(LazyThreadSafetyMode.NONE) { policy.accepts(state.address) }
    val hasExtensionCatalogs get() = policy.online && mode == BrowsingMode.REGULAR
    val siteKey by lazy(LazyThreadSafetyMode.NONE) {
        if (state.home || state.loading || state.failure != null) null else SiteKey.from(state.selected, state.address, policy)
    }

    fun enabled(command: BrowserCommand): Boolean = with(state) {
        if (fullscreen) return command == BrowserCommand.BACK
        if (mode == BrowsingMode.PRIVATE && !privateVisibility.permits(command)) return false
        when (command) {
            BrowserCommand.BACK -> canBack
            BrowserCommand.FORWARD -> canForward
            BrowserCommand.ADDRESS, BrowserCommand.CLOSE_TAB -> selected != null
            BrowserCommand.HOME_SEARCH -> home && selected != null
            BrowserCommand.NEXT_TAB, BrowserCommand.PREVIOUS_TAB -> neighbor(command) != null
            BrowserCommand.REFRESH -> selected != null && !home && !loading && failure != PageFailure.RETURN_ONLY
            BrowserCommand.STOP -> selected != null && !home && loading
            BrowserCommand.SITE -> siteKey != null
            BrowserCommand.PRINT -> siteKey != null && !awaitingFirstFrame && !showProgress &&
                !extensionManager && networkFailure == null
            BrowserCommand.SHARE, BrowserCommand.SHARE_QR -> policy.online && selected != null &&
                !home && !showProgress && !awaitingFirstFrame && failure == null && !extensionManager &&
                address.length <= 8192 && pageAllowed
            BrowserCommand.HISTORY -> hasHistory && selected != null
            BrowserCommand.EXTENSIONS -> policy != NavigationPolicy.OFFLINE && selected != null
            BrowserCommand.BOOKMARKS -> hasBookmarks && selected != null
            BrowserCommand.SAVE_BOOKMARK -> hasBookmarks && Bookmark.fromPage(state) != null
            BrowserCommand.OPEN_FILE, BrowserCommand.DOWNLOADS -> policy != NavigationPolicy.OFFLINE && selected != null
            BrowserCommand.DESKTOP -> selected != null && desktop != null && !home && !loading && !extensionManager
            BrowserCommand.FIND, BrowserCommand.TEXT_SIZE, BrowserCommand.VIDEOS ->
                !home && failure == null && !extensionManager && selected != null && pageAllowed
            BrowserCommand.PIN_DESKTOP -> mode == BrowsingMode.REGULAR && enabled(BrowserCommand.PRINT) &&
                enabled(BrowserCommand.SHARE)
            BrowserCommand.PIN_HOME -> mode == BrowsingMode.REGULAR && enabled(BrowserCommand.SHARE)
            BrowserCommand.MENU -> policy != NavigationPolicy.OFFLINE
            BrowserCommand.NEW_TAB, BrowserCommand.NEW_PRIVATE, BrowserCommand.HOME,
            BrowserCommand.TABS, BrowserCommand.SEARCH_SETTINGS, BrowserCommand.DIAGNOSTICS,
            BrowserCommand.MENU_SETTINGS, BrowserCommand.EDIT_MENU -> true
        }
    }

    /** Never cross a privacy boundary, even when the last tab wraps to the first. */
    fun neighbor(command: BrowserCommand): TabId? {
        val step = when (command) {
            BrowserCommand.NEXT_TAB -> 1
            BrowserCommand.PREVIOUS_TAB -> -1
            else -> return null
        }
        val visible = modeTabs
        val index = visible.indexOf(state.selected)
        if (visible.size < 2 || index < 0) return null
        return visible[(index + step + visible.size) % visible.size].id
    }
}
