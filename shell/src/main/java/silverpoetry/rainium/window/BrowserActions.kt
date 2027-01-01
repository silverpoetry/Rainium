package silverpoetry.rainium.window

import silverpoetry.rainium.platform.BrowserViewport
import silverpoetry.rainium.address.WebAddress
import android.view.KeyEvent
import androidx.compose.runtime.*
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.browser.BrowserCommand.*

/** Intercept browser shortcuts before a focused renderer can consume them. */
class BrowserKeyHost @JvmOverloads constructor(
    context: android.content.Context,
    private val actions: BrowserActions? = null,
) :
    android.widget.FrameLayout(context) {
    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN && width > 0 && height > 0)
            actions?.noteTouch(event.x / width, event.y / height)
        return super.dispatchTouchEvent(event)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        actions?.dispatch(event) == true || super.dispatchKeyEvent(event)
}

/** One per activity. Always resolve live state at invocation, including physical key events. */
class BrowserActions(
    private val browser: BrowserViewport,
    private val current: () -> WindowState,
    private val settings: (() -> Unit)?,
    internal val chromiumVersion: String,
    internal val noticeResource: Int,
    internal val openCredits: () -> Boolean,
    internal val bookmarks: Bookmarks? = null,
    preferences: android.content.SharedPreferences? = null,
    internal val returnToCaller: () -> Boolean = { false },
    internal val transfer: ProfileTransfer? = null,
    internal val appDecisions: AppDecisions? = null,
    internal val showingPrompt: () -> Boolean = { false },
) {
    val updates = ReleaseCheck(preferences)
    val storeUpdates = StoreUpdates(preferences)
    private val introduction = preferences
    internal val needsIntroduction get() = introduction?.getBoolean("setup_seen_1", false) == false
    internal fun introductionSeen() { introduction?.edit()?.putBoolean("setup_seen_1", true)?.apply() }
    internal var showExtensionSettings by mutableStateOf(false)
    internal var showUpdates by mutableStateOf(false)
    internal fun visitExtension(url: String): Boolean =
        regularPage && browser.policy.accepts(url) && browser.navigate(url)
    internal fun extensionTools(): Boolean = regularPage && browser.openExtensions()
    internal var showPrivateSettings by mutableStateOf(false)
    internal fun privateExtensions() = browser.privateExtensions()
    internal val enginePromptPending get() = current().repost != null
    internal fun inventory() = browser.extensionInventory()
    internal fun changeExtension(item: PrivateExtension, action: ExtensionChange) = browser.changeExtension(item, action)
    internal fun allowPrivateExtensions(allow: Boolean) = browser.allowPrivateExtensions(allow)
    internal fun shortcutFor(id: String) = current().extensionActions.firstOrNull { it.id == id }
    internal fun setPrivateAccess(item: PrivateExtension, enable: Boolean) = browser.setPrivateAccess(item, enable)
    internal val regularPage get() = current().selected?.mode == BrowsingMode.REGULAR
    internal fun releasePage(tag: String?): Boolean {
        val url = tag?.let(RainiumRelease::page) ?: RainiumRelease.PAGE
        if (!browser.navigate(url)) return false
        if (tag != null) updates.dismiss(tag)
        return true
    }

    internal var treeRevision by mutableIntStateOf(0)
        private set
    internal var visitsRevision by mutableIntStateOf(0)
        private set
    fun libraryChanged(books: Boolean) {
        if (books) treeRevision++ else visitsRevision++
    }
    internal var profileRevision by mutableIntStateOf(0)
        private set
    internal var changes: Set<BackupSection> = emptySet()
        private set

    internal fun imported(summary: TransferSummary) {
        refreshSettings(summary.sections)
    }

    internal fun refreshSettings(sections: Set<BackupSection>) {
        changes = sections
        if (BackupSection.OPTIONS in changes) options.reload()
        profileRevision++
    }

    private var touchTime = 0L
    private var touch = androidx.compose.ui.graphics.TransformOrigin.Center
    internal fun noteTouch(x: Float, y: Float) {
        touch = androidx.compose.ui.graphics.TransformOrigin(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
        touchTime = android.os.SystemClock.uptimeMillis()
    }
    internal var newTab by mutableStateOf<NewTabRequest?>(null)
        private set
    internal fun finishArrival(request: NewTabRequest) {
        if (newTab === request) newTab = null
    }

    internal fun createTab(mode: BrowsingMode): NewTabRequest? {
        val ctx = context()
        if (!ctx.enabled(BrowserCommand.newTab(mode))) return null
        val origin = if (touchTime > 0 && android.os.SystemClock.uptimeMillis() - touchTime < 1000) touch
            else androidx.compose.ui.graphics.TransformOrigin(.5f, .82f)
        // Chromium publishes the selected tab in a later, coalesced model update.
        val request = NewTabRequest(ctx.state, mode, origin)
        newTab = request
        browser.open(mode)
        return request
    }

    /** A home can still be expanding from the Add button as the grid finishes fading out. */
    internal fun dismissOverview() {
        if (panel != TABS) return
        gestures.reset()
        overviewMode = null
        panel = null
    }
    internal var configuring = false
    internal var library by mutableStateOf(LibrarySession())
        private set
    private var collectionReturn: Triple<TabInfo, BrowserCommand, String>? = null

    internal fun forgetDetachedLibrary(tab: TabInfo?) {
        if (library.owner == null || library.owner == tab) return
        if (panel == BOOKMARKS || panel == HISTORY) dismiss()
        collectionReturn = null
        library = LibrarySession()
    }
    internal fun openFromCollection(command: BrowserCommand, url: String): Boolean {
        val ctx = context()
        val tab = ctx.state.selected ?: return false
        if (library.owner != tab || panel != command || !ctx.enabled(command)) return false
        if (!browser.navigate(url)) return false
        collectionReturn = Triple(tab, command, url)
        dismiss()
        return true
    }

    internal fun restoreCollection(): Boolean {
        val origin = collectionReturn ?: return false
        collectionReturn = null
        val state = current()
        if (state.selected != origin.first || library.owner != origin.first || state.address != origin.third || !context().enabled(origin.second)) return false
        panel = origin.second
        return true
    }
    internal val options = BrowserPreferences(browser, preferences)
    internal fun zoomExceptions() = if (regularPage) browser.zoomExceptions() else emptyMap()
    internal fun setHostZoom(host: String, percent: Int) = regularPage && browser.setHostZoom(host, percent)
    internal fun defaultZoom() = browser.defaultZoom()
    internal fun adjustDefaultZoom(percent: Int) = browser.setDefaultZoom(percent)
    internal fun startCandidate() = current().address.takeIf {
        regularPage && browser.policy.accepts(it)
    }.orEmpty()
    fun usesSystemStyle() = options[Option.MIUIX]
    internal val profileData = ProfileDataActions(browser, appDecisions)
    internal val menu = BrowserMenuState()
    internal val menuOpen get() = menu.visible
    internal val gestures = BarGestures()
    internal var panel by mutableStateOf<BrowserCommand?>(null)
        private set
    /** The overview may show a different group without making its tabs active. */
    internal var overviewMode by mutableStateOf<BrowsingMode?>(null)
        private set
    internal fun showTabGroup(group: BrowsingMode) {
        if (panel == TABS) overviewMode = group
    }
    internal var pendingUndo by mutableStateOf<ClosedGroup?>(null)
        private set

    internal fun dismissBySwipe(tab: TabInfo) {
        val state = current()
        if (panel != TABS || (overviewMode ?: state.selected?.mode) != tab.mode) return
        if (tab.id in state.pinned || state.tabs.none { it.id == tab.id && it.mode == tab.mode }) return
        closeTabs(setOf(tab.id))
    }

    internal fun closeTabs(ids: Set<TabId>) {
        val affected = current().tabs.filter { it.id in ids }
        if (affected.size != ids.size || affected.isEmpty()) return
        val group = affected.first().mode
        val lastInGroup = current().tabs.none { it.mode == group && it.id !in ids }
        val result = browser.removeTabs(ids)
        if (result.count == 0) return
        pendingUndo = result.undo
        if (lastInGroup && panel == TABS) dismiss()
    }

    internal fun clearUndo(key: Long) {
        if (pendingUndo?.key == key) pendingUndo = null
    }

    internal fun restoreClosed(key: Long) {
        pendingUndo = null
        if (browser.reopen(key)) dismiss()
    }

    internal class DesktopHelp(val settings: Boolean, val message: String? = null)
    fun showInstallMessage(message: String) {
        if (message.isNotBlank()) desktopHelp = DesktopHelp(false, message)
    }
    internal var desktopHelp by mutableStateOf<DesktopHelp?>(null)
        private set

    fun showDesktopHelp(settings: Boolean) { desktopHelp = DesktopHelp(settings) }
    internal fun finishDesktopHelp(event: DesktopHelp) {
        if (desktopHelp === event) desktopHelp = null
    }

    internal class AppFailure(val website: String?, val resolve: (Boolean) -> Unit)
    internal var appFailure by mutableStateOf<AppFailure?>(null)
        private set

    fun showAppFailure(website: String?, resolve: (Boolean) -> Unit): () -> Unit {
        val event = AppFailure(website, resolve)
        appFailure = event
        return { if (appFailure === event) appFailure = null }
    }

    internal fun finishAppFailure(event: AppFailure, open: Boolean) {
        if (appFailure !== event) return
        appFailure = null
        event.resolve(open)
    }

    internal class Denial(val site: SiteKey, val document: Long, val feature: SiteFeature)
    internal var denial by mutableStateOf<Denial?>(null)
        private set
    private val lastDenied = mutableMapOf<SiteFeature, Long>()
    fun resetSiteNotices() {
        desktopHelp = null
        appFailure = null
        lastDenied.clear()
        denial = null
    }
    internal var siteFocus: SiteFeature? = null
        private set

    fun siteDenied(address: String, feature: SiteFeature) {
        val state = current()
        if (!feature.permission || state.address != address || hasForegroundPanel() ||
            state.home || state.fullscreen || state.extensionPanel != null) return
        val now = android.os.SystemClock.uptimeMillis()
        if (lastDenied[feature]?.let { now - it < 10_000 } == true) return
        val key = context().siteKey ?: return
        lastDenied[feature] = now
        denial = Denial(key, state.documentEpoch, feature)
    }

    internal fun finishDenial(event: Denial, edit: Boolean) {
        if (denial !== event) return
        denial = null
        if (edit && !hasForegroundPanel() && current().documentEpoch == event.document &&
            context().siteKey == event.site && run(SITE)) {
            siteFocus = event.feature
            lastDenied.remove(event.feature)
        }
    }

    internal var site by mutableStateOf<SiteControls?>(null)
        private set

    internal var shareTarget by mutableStateOf<Pair<TabInfo, String>?>(null)
        private set
    internal var sharedLink by mutableStateOf<String?>(null)
        private set

    internal fun shareLink(url: String) {
        val ctx = context()
        if (!ctx.enabled(SHARE) || !browser.policy.accepts(url)) return
        dismiss()
        shareTarget = checkNotNull(ctx.state.selected) to ctx.state.address
        sharedLink = url
        panel = SHARE
    }

    internal var sharedText by mutableStateOf<String?>(null)
        private set
    fun editSharedText(text: String) {
        dismiss()
        sharedText = text
        panel = ADDRESS
    }

    internal var downloading by mutableStateOf<WebTransfer?>(null)
        private set
    internal var downloaded by mutableStateOf<Long?>(null)
        private set

    // Only the glyph reads byte counts. A menu or tab change must not cancel a transfer.
    private var regularReview by mutableStateOf(false)
    private var privateReview by mutableStateOf(false)
    fun updateReviews(regular: Boolean, incognito: Boolean) {
        regularReview = regular
        privateReview = incognito
    }
    internal fun needsReview(mode: BrowsingMode) =
        if (mode == BrowsingMode.PRIVATE) privateReview else regularReview
    private val running by derivedStateOf { downloading != null }
    internal fun hasTransfer(mode: BrowsingMode) =
        needsReview(mode) || (mode == BrowsingMode.REGULAR && running)
    internal val hasDownloadResult by derivedStateOf { downloaded != null }

    internal var askNotices by mutableStateOf(false)
    fun askDownloadPermission() { askNotices = true }

    private val targets = mutableStateListOf<SavePrompt>()
    internal val savePrompt get() = targets.firstOrNull()

    fun requestDownloadTarget(kind: String, name: String, bytes: Long, locations: List<String>,
                              selected: Int, privateMode: Boolean,
                              reply: java.util.function.BiConsumer<Int, String>): Runnable {
        val prompt = SavePrompt(kind, name, bytes, locations, selected, privateMode, reply)
        val mode = if (privateMode) BrowsingMode.PRIVATE else BrowsingMode.REGULAR
        if (targets.size >= 8 || current().selected?.mode != mode) reply.accept(-1, "")
        else targets.add(prompt)
        return Runnable { targets.remove(prompt) }
    }

    internal fun answer(prompt: SavePrompt, index: Int, name: String) {
        if (targets.remove(prompt)) prompt.reply.accept(index, name)
    }

    fun cancelDownloadTargets() {
        askNotices = false
        targets.toList().forEach { answer(it, -1, "") }
    }

    fun updateDownload(item: WebTransfer?) {
        downloading = item?.takeIf { it.mode == BrowsingMode.REGULAR && it.phase == DownloadPhase.RUNNING }
    }
    internal var document by mutableStateOf<silverpoetry.rainium.documents.DocumentSource?>(null)
        private set

    fun offerDownload(id: Long): Boolean {
        if (id <= 0 || current().selected?.mode != BrowsingMode.REGULAR || menuOpen ||
            panel != null || configuring || current().fullscreen) return false
        downloaded = id
        return true
    }

    internal var downloadAddress by mutableStateOf<String?>(null)
        private set

    fun offerLinkDownload(address: String, sendDirect: ((WebAddress) -> Boolean)? = null): Boolean {
        if (hasForegroundPanel() || current().fullscreen || current().selected?.mode != BrowsingMode.REGULAR) return false
        val link = browser.policy.resolve(address) ?: return false
        // Returning true consumes Chromium's transfer. Never queue a second copy.
        if (sendDirect?.invoke(link) == true) return true
        if (!run(DOWNLOADS)) return false
        downloadAddress = address
        return true
    }

    internal fun takeDownloadAddress() { downloadAddress = null }

    fun showDownloads() {
        dismiss()
        run(DOWNLOADS)
    }

    fun hasForegroundPanel(): Boolean = panel != null || menuOpen || configuring
    fun dismissDownload() { downloaded = null }

    fun clearDownload() {
        downloaded = null
        downloading = null
    }

    internal fun canOpenDownload(id: Long): Boolean =
        id == downloaded && current().selected?.mode == BrowsingMode.REGULAR &&
            panel == null && !menuOpen && !configuring && !current().fullscreen

    internal fun previewDownload(file: silverpoetry.rainium.documents.DocumentSource) {
        if (run(OPEN_FILE)) document = file
    }

    fun dismiss() {
        gestures.reset()
        newTab = null
        downloadAddress = null
        document = null
        dismissDownload()
        menu.dismiss()
        shareTarget = null
        sharedLink = null
        sharedText = null
        overviewMode = null
        panel = null
        site = null
        siteFocus = null
        denial = null
    }

    internal fun backMenu() {
        if (menuOpen && !menu.popExtensions()) dismiss()
    }

    internal fun openCatalog(catalog: ExtensionCatalog): Boolean {
        if (!menuOpen || !context().enabled(EXTENSIONS) || !browser.openExtensionCatalog(catalog)) return false
        dismiss()
        return true
    }

    internal fun desktop(state: WindowState, enabled: Boolean): Boolean {
        val tab = state.selected ?: return false
        if (state.loading || state.desktop == null) return false
        // Never save a click from a stale menu (navigation, tab switch, POST).
        if (!browser.requestDesktop(tab.id, state.address, enabled)) return false
        options.set(Option.DESKTOP, enabled)
        return true
    }

    internal fun icon(item: ExtensionShortcut) = browser.extensionIcon(item)

    internal fun invokePinned(item: ExtensionShortcut): Boolean {
        if (menuOpen || panel != null) return false
        if (!item.executable && current().extensionActions.any { it.id == item.id }) {
            menu.open(item.id)
            return true
        }
        return browser.invokeExtension(item) != ExtensionInvocation.REJECTED
    }

    fun closeExtensionsMenu() {
        if (menuOpen) dismiss()
    }

    internal fun invoke(item: ExtensionShortcut): Boolean {
        if (!menuOpen || browser.invokeExtension(item) == ExtensionInvocation.REJECTED) return false
        closeExtensionsMenu()
        return true
    }

    internal fun context(): CommandContext {
        val state = current()
        val access = options.privateVisibility
        val visible = if (state.selected?.mode != BrowsingMode.PRIVATE) access else access.copy(
            extensionIds = state.extensionActions.filter { it.owner == state.selected?.id }.mapTo(mutableSetOf()) { it.id })
        return CommandContext(state, browser.policy, browser.historyStore != null, bookmarks != null, visible)
    }

    internal fun run(command: BrowserCommand): Boolean {
        val ctx = context()
        if (command == BACK && menuOpen) { backMenu(); return true }
        if (command == BACK && panel == null && ctx.state.webSelection != null) {
            ctx.state.webSelection?.dismiss()
            return true
        }
        if (command == BACK && restoreCollection()) return true
        if (!ctx.enabled(command)) return false
        if (command in listOf(BOOKMARKS, HISTORY) && panel !in listOf(BOOKMARKS, HISTORY)) {
            library = LibrarySession(ctx.state.selected)
            collectionReturn = null
        }
        dismiss()
        when (command) {
            BACK -> return browser.back()
            FORWARD -> browser.forward()
            HOME -> {
                val url = options.startPage
                if (regularPage && url.isNotEmpty() && url != StartPage.BLANK) return browser.navigate(url)
                browser.showHome()
            }
            NEW_TAB, NEW_PRIVATE -> createTab(if (command == NEW_PRIVATE) BrowsingMode.PRIVATE else BrowsingMode.REGULAR)
            CLOSE_TAB -> closeTabs(setOf(checkNotNull(ctx.state.selected).id))
            NEXT_TAB, PREVIOUS_TAB -> browser.select(checkNotNull(ctx.neighbor(command)))
            REFRESH, STOP -> browser.reloadOrStop()
            EXTENSIONS -> if (ctx.mode == BrowsingMode.PRIVATE) {
                menu.open()
                menu.showExtensions()
            } else showExtensionSettings = true
            MENU_SETTINGS, EDIT_MENU -> return false // Dispatched by the menu host.
            SHARE, SHARE_QR, PIN_DESKTOP -> {
                shareTarget = checkNotNull(ctx.state.selected) to ctx.state.address
                panel = command
            }
            PRINT -> return browser.printPage(checkNotNull(ctx.siteKey))
            SITE -> {
                site = browser.siteControls(checkNotNull(ctx.siteKey)) ?: return false
                panel = SITE
            }
            DESKTOP -> return desktop(ctx.state, ctx.state.desktop != true)
            OPEN_FILE, DOWNLOADS, FIND, TEXT_SIZE, VIDEOS, PIN_HOME,
            HISTORY, ADDRESS, HOME_SEARCH, BOOKMARKS, SAVE_BOOKMARK -> panel = command
            TABS -> {
                overviewMode = ctx.mode
                panel = TABS
            }
            MENU -> menu.open()
            SEARCH_SETTINGS -> if (settings == null) panel = SEARCH_SETTINGS else settings.invoke()
            DIAGNOSTICS -> panel = DIAGNOSTICS
        }
        return true
    }

    private val held = mutableSetOf<Pair<Int, Int>>()

    fun dispatch(event: KeyEvent): Boolean {
        val key = event.deviceId to event.keyCode
        if (event.action == KeyEvent.ACTION_UP) return held.remove(key)
        if (event.action != KeyEvent.ACTION_DOWN) return false
        if (event.repeatCount != 0) return key in held
        held.remove(key)
        if (configuring || menuOpen || panel != null || showingPrompt() || current().extensionPanel != null) return false
        val zoom = zoomShortcut(event.keyCode, event.modifiers)
        if (zoom != null) {
            val currentZoom = browser.pageZoom() ?: return false
            val percent = if (zoom == 0) (browser.defaultZoom() ?: 100) else
                (currentZoom + zoom).coerceIn(PageReading.MIN_ZOOM, PageReading.MAX_ZOOM)
            if (!browser.setPageZoom(percent)) return false
        } else {
            val command = shortcut(event.keyCode, event.modifiers, current().selected?.mode) ?: return false
            if (!run(command)) return false
        }
        held.add(key)
        return true
    }
}

internal fun zoomShortcut(code: Int, modifiers: Int): Int? {
    val ctrl = modifiers and KeyEvent.META_CTRL_ON != 0
    if (!ctrl || modifiers and (KeyEvent.META_ALT_ON or KeyEvent.META_META_ON or KeyEvent.META_FUNCTION_ON) != 0)
        return null
    return when (code) {
        KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_NUMPAD_ADD, KeyEvent.KEYCODE_EQUALS -> 10
        KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> -10
        KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_NUMPAD_0 -> 0
        else -> null
    }
}

internal fun shortcut(code: Int, modifiers: Int, mode: BrowsingMode?): BrowserCommand? {
    val ctrl = KeyEvent.META_CTRL_ON
    val shift = KeyEvent.META_SHIFT_ON
    val alt = KeyEvent.META_ALT_ON
    val generic = modifiers and (KeyEvent.META_CTRL_LEFT_ON or KeyEvent.META_CTRL_RIGHT_ON or
        KeyEvent.META_SHIFT_LEFT_ON or KeyEvent.META_SHIFT_RIGHT_ON or
        KeyEvent.META_ALT_LEFT_ON or KeyEvent.META_ALT_RIGHT_ON).inv()
    return when (generic) {
        0 -> when (code) {
            KeyEvent.KEYCODE_FORWARD -> FORWARD
            KeyEvent.KEYCODE_F5 -> REFRESH
            else -> null
        }
        ctrl -> when (code) {
            KeyEvent.KEYCODE_L -> ADDRESS
            KeyEvent.KEYCODE_T -> BrowserCommand.newTab(mode ?: BrowsingMode.REGULAR)
            KeyEvent.KEYCODE_W -> CLOSE_TAB
            KeyEvent.KEYCODE_R -> REFRESH
            KeyEvent.KEYCODE_H -> HISTORY
            KeyEvent.KEYCODE_F -> FIND
            KeyEvent.KEYCODE_J -> DOWNLOADS
            KeyEvent.KEYCODE_P -> PRINT
            KeyEvent.KEYCODE_O -> OPEN_FILE
            KeyEvent.KEYCODE_D -> SAVE_BOOKMARK
            KeyEvent.KEYCODE_B -> BOOKMARKS
            KeyEvent.KEYCODE_TAB -> NEXT_TAB
            else -> null
        }
        ctrl or shift -> when (code) {
            KeyEvent.KEYCODE_N -> NEW_PRIVATE
            KeyEvent.KEYCODE_E -> EXTENSIONS
            KeyEvent.KEYCODE_TAB -> PREVIOUS_TAB
            else -> null
        }
        alt -> when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> BACK
            KeyEvent.KEYCODE_DPAD_RIGHT -> FORWARD
            KeyEvent.KEYCODE_MOVE_HOME -> HOME
            else -> null
        }
        else -> null
    }
}
