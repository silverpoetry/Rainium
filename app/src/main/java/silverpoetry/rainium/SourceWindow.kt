package silverpoetry.rainium

import android.os.Build
import android.view.View
import android.view.ViewGroup
import androidx.core.view.doOnPreDraw
import silverpoetry.rainium.design.useTransparentSystemBars
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.snapshotFlow
import silverpoetry.rainium.window.FirstLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import silverpoetry.rainium.browser.BrowsingMode
import silverpoetry.rainium.browser.WindowState
import silverpoetry.rainium.browser.ToolbarKind
import silverpoetry.rainium.chromium.SourceTabs
import silverpoetry.rainium.chromium.SourceViewport
import silverpoetry.rainium.feature.search.SearchModel
import silverpoetry.rainium.search.isResultPage
import silverpoetry.rainium.search.sameSearch
import silverpoetry.rainium.browser.BrowserOption
import silverpoetry.rainium.local.*
import silverpoetry.rainium.window.BrowserActions
import silverpoetry.rainium.platform.DownloadPromptHost
import silverpoetry.rainium.platform.DownloadTarget
import silverpoetry.rainium.platform.LocalNetworkHost

/** Single editable window, bound to Chromium as soon as the profile is ready. */
class SourceWindow(private val host: ComponentActivity, private val source: SourceTabs,
                   nativePane: FrameLayout, private val launch: SourceLaunch, notices: Int, chromiumVersion: String) : AutoCloseable {
    private var state by mutableStateOf(WindowState())
    private var mounted = false
    private var privateRecents: Boolean? = null
    private val root = host.noBackupFilesDir
    private val home = FileHome(root)
    private val toolbar = FileToolbar(root)
    @Volatile private var initial: FirstLayout? = null
    init {
        // Overlap disk reads with composing the window. An unreadable / slow store
        // takes the existing asynchronous recovery path, never a UI-thread wait.
        host.lifecycleScope.launch(Dispatchers.IO) {
            try {
                initial = FirstLayout(home.read(), ToolbarKind.entries.associateWith(toolbar::read))
            } catch (_: java.io.IOException) { /* BrowserScreen reports per-store errors. */ }
        }
    }
    private val session = SourceViewport(nativePane, source, ::present)
    private val profile = BrowserProfile(host, root, false, session, source::localFavicon)
    // Loading the catalog overlaps the rest of the window setup.
    private val searchModel = host.viewModels<SearchModel> {
        viewModelFactory { initializer { SearchModel(FileCatalog(root, silverpoetry.rainium.search.SearchCatalog(global = "bing")), FileEngineIcons(root)) } }
    }.value
    private val preferences = host.browserOptions
    fun regularStartPage(): String = silverpoetry.rainium.browser.StartPage.read(
        preferences.all[silverpoetry.rainium.browser.StartPage.KEY])
    fun keepPrivateOnClose(): Boolean = preferences.getBoolean(
        BrowserOption.KEEP_PRIVATE.key, BrowserOption.KEEP_PRIVATE.initial)
    private val appDecisions = LocalAppDecisions(host.applicationContext)
    private val commands = BrowserActions(
        session, { state }, settings = null,
        chromiumVersion = chromiumVersion,
        noticeResource = notices,
        openCredits = { source.load("chrome://credits/") },
        returnToCaller = ::leaveExternal,
        bookmarks = profile.books, preferences = preferences,
        transfer = profile.transfer, appDecisions = appDecisions,
    )

    val appLinks = AppLinkRouter(host, session, appDecisions, commands::showAppFailure)

    init {
        check(host.packageName in setOf(
            "silverpoetry.rainium.browser", "silverpoetry.rainium.source", "silverpoetry.rainium.review",
        ))
        // The window and the native profile consult the same live policy before
        // committing a visit. Never delete an older visit to implement a preference.
        session.recordNavigation = { url ->
            preferences.getBoolean(BrowserOption.SAVE_HISTORY.key, true) &&
                (preferences.getBoolean(BrowserOption.SAVE_SEARCH_HISTORY.key, true) ||
                    searchModel.state.value.catalog?.isResultPage(url) == false)
        }
        session.sameSearch = { previous, next ->
            searchModel.state.value.catalog?.sameSearch(previous, next) == true
        }
        session.dismissExtensions = commands::closeExtensionsMenu
        session.downloads.progress = commands::updateDownload
        session.downloads.started = {
            if (host.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) &&
                state.selected?.mode == BrowsingMode.REGULAR) commands.askDownloadPermission()
        }
        session.downloads.attention = commands::updateReviews
        session.downloads.published = { id ->
            if (host.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
                commands.offerDownload(id)
            }
        }
        session.start()
        host.lifecycleScope.launch {
            host.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
                launch {
                    snapshotFlow {
                        commands.storeUpdates.automatic && commands.storeUpdates.catalog != null &&
                            state.selected?.mode == BrowsingMode.REGULAR
                    }.collectLatest { enabled ->
                        if (!enabled) return@collectLatest
                        delay(18_000)
                        commands.storeUpdates.restore()
                        while (true) {
                            commands.storeUpdates.check(manual = false)
                            delay(3_600_000)
                        }
                    }
                }
                snapshotFlow { commands.updates.automatic && state.selected?.mode == BrowsingMode.REGULAR }
                    .collectLatest { enabled ->
                        if (!enabled) return@collectLatest
                        delay(15_000)
                        while (true) {
                            commands.updates.check(manual = false)
                            delay(3_600_000)
                        }
                    }
            }
        }
    }

    companion object {
        fun shouldStartPrivate(context: android.content.Context): Boolean {
            val prefs = context.browserOptions
            return prefs.getBoolean(BrowserOption.KEEP_PRIVATE.key, BrowserOption.KEEP_PRIVATE.initial) &&
                prefs.getBoolean(BrowserOption.ACTIVE_PRIVATE_KEY, false)
        }

        fun clearPrivateStart(context: android.content.Context) {
            context.browserOptions.edit().remove(BrowserOption.ACTIVE_PRIVATE_KEY).apply()
        }

        fun sharedText(raw: String): String? {
            if (raw.length > 8192) return null
            return raw.replace(Regex("[\\r\\n\\t]+"), " ").trim()
                .takeIf { it.isNotEmpty() && it.none(Char::isISOControl) }
        }
    }

    private var library: ProfileLibrary? = null
    fun canChooseDownloader(url: String): Boolean =
        silverpoetry.rainium.address.WebAddress.parse(url) != null && url.length <= 8192

    fun chooseDownloader(url: String, explicit: Boolean, onSent: Runnable?): Boolean {
        // Long-press “Choose downloader” always opens the one-off editor.
        if (explicit) return commands.offerLinkDownload(url)
        val target = DownloadTarget.preferred(host)
        if (target == DownloadTarget.Rainium) return false
        return commands.offerLinkDownload(url) { address ->
            target is DownloadTarget.App && (host as? DownloadPromptHost)?.askBeforeSaving(external = true) == false &&
                host.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) &&
                !host.isFinishing && !host.isDestroyed && !(address.localNetwork && host is LocalNetworkHost) &&
                target.send(host, address).also { sent -> if (sent) onSent?.run() }
        }
    }

    fun bindLibrary(engine: LibraryEngine) {
        library?.close()
        library = ProfileLibrary(engine, profile, commands, host.lifecycleScope, session.recordNavigation)
    }

    fun editSharedText(text: String) = commands.editSharedText(text)
    fun dismissOverlays() = commands.dismiss()

    fun showInstallMessage(message: String) = commands.showInstallMessage(message)
    fun showDesktopHelp(settings: Boolean) = commands.showDesktopHelp(settings)

    fun showDownloads(privateMode: Boolean) {
        if ((state.selected?.mode == BrowsingMode.PRIVATE) == privateMode) commands.showDownloads()
    }

    fun siteDenied(address: String, feature: silverpoetry.rainium.browser.SiteFeature) {
        commands.siteDenied(address, feature)
    }

    fun websitePermission(message: String, originEnd: Int, feature: silverpoetry.rainium.browser.SiteFeature?,
        deny: String, once: String, allow: String, accuracy: Int,
        guard: Long, filtered: Runnable, answer: java.util.function.BiConsumer<Int, Boolean>) =
        silverpoetry.rainium.window.WebsiteRequest(host, commands.usesSystemStyle(),
            state.selected?.mode == BrowsingMode.PRIVATE, message, originEnd, feature, deny, once, allow,
            accuracy, guard, filtered, answer)

    fun requestDownloadTarget(kind: String, name: String, bytes: Long, locations: List<String>,
                              selected: Int, privateMode: Boolean,
                              reply: java.util.function.BiConsumer<Int, String>): Runnable =
        commands.requestDownloadTarget(kind, name, bytes, locations, selected, privateMode, reply)


    private fun leaveExternal(): Boolean {
        if (commands.hasForegroundPanel() || state.fullscreen || state.webChoice != null ||
            state.repost != null || state.extensionPanel != null || state.documentCanGoBack) return false
        return source.leaveExternal()
    }

    private fun present(next: WindowState) {
        if (state.selected != next.selected || state.documentEpoch != next.documentEpoch) commands.resetSiteNotices()
        if (state.selected != next.selected) commands.dismissDownload()
        if (state.selected?.mode != next.selected?.mode) {
            commands.cancelDownloadTargets()
            next.selected?.mode?.let { mode ->
                val keepPrivate = mode == BrowsingMode.PRIVATE && keepPrivateOnClose()
                val recorded = preferences.getBoolean(BrowserOption.ACTIVE_PRIVATE_KEY, false)
                if (keepPrivate != recorded) {
                    val editor = preferences.edit()
                    if (keepPrivate) editor.putBoolean(BrowserOption.ACTIVE_PRIVATE_KEY, true)
                    else editor.remove(BrowserOption.ACTIVE_PRIVATE_KEY)
                    editor.apply()
                }
            }
        }
        if (Build.VERSION.SDK_INT >= 33) {
            val hidden = next.tabs.any { it.mode == BrowsingMode.PRIVATE }
            if (privateRecents != hidden) host.setRecentsScreenshotEnabled(!hidden)
            privateRecents = hidden
        }
        state = next
        if (mounted) return
        mounted = true
        host.window.useTransparentSystemBars()
        val frame = FrameLayout(host).apply {
            // InsetObserver consumes the bars on the way to the old coordinator.
            // Start the Rainium branch with the raw, current insets exactly once.
            setOnApplyWindowInsetsListener { view, incoming -> view.rootWindowInsets ?: incoming }
        }
        // ComponentActivity installs lifecycle, saved-state and ViewModel owners here.
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        host.addContentView(frame, ViewGroup.LayoutParams(match, match))
        host.setBrowserWindow(session, { state }, commands, home, toolbar, searchModel,
            overlays = {}, container = frame, firstLayout = { initial }) {
            source.publishPlayback(it)
        }
        frame.doOnPreDraw { launch.firstLayout(frame) }
        frame.requestApplyInsets()
    }

    fun setVisible(visible: Boolean) {
        if (!visible) appLinks.cancel()
        session.setVisible(visible)
    }

    fun stopped() = session.stopped()

    override fun close() {
        commands.cancelDownloadTargets()
        library?.close()
        library = null
        appLinks.cancel()
        session.close()
        session.historyStore?.close()
        profile.books.close()
        home.releasePreview()
    }
}

/** Keep the OS launch view until the first Rainium layout. Never block native
 * initialization or stop an Android permission or recovery dialog being drawn. */
class SourceLaunch : AutoCloseable {
    private var ready = false
    private var firstTab: Int? = null
    private var frame: View? = null

    /** Only for an initial HTTP(S) intent. A warm link must never restart the splash. */
    fun expectDocument(id: Int) {
        if (!ready && frame == null) firstTab = id
    }

    fun waitingFor(id: Int): Boolean = !ready && firstTab == id

    private var afterLayout: Runnable? = null
    fun afterLayout(action: Runnable) { afterLayout = action }

    fun firstLayout(content: View) {
        afterLayout?.let { content.postOnAnimation(it) }
        afterLayout = null
        if (ready || firstTab == null) {
            close()
            return
        }
        // Never block composition or the content compositor. If the origin is slow
        // or requires user input, show working browser controls after a short bound.
        frame = content
        content.postDelayed(timeout, 700L)
    }

    fun documentReady(id: Int) {
        if (!waitingFor(id)) return
        firstTab = null
        frame?.postOnAnimation(timeout)
    }

    private var release: (() -> Unit)? = null
    private val timeout = Runnable { close() }

    fun prepare(host: ComponentActivity, controls: View?) {
        controls?.apply {
            alpha = 0f
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        if (Build.VERSION.SDK_INT >= 31) {
            host.splashScreen.setOnExitAnimationListener { splash ->
                if (ready) splash.remove() else {
                    release = {
                        splash.removeCallbacks(timeout)
                        splash.remove()
                    }
                    splash.postDelayed(timeout, 2500)
                }
            }
        }
    }

    override fun close() {
        afterLayout = null
        ready = true
        firstTab = null
        frame?.removeCallbacks(timeout)
        frame = null
        release?.invoke()
        release = null
    }
}
