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
import silverpoetry.rainium.window.FirstLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import silverpoetry.rainium.browser.BrowserOption
import silverpoetry.rainium.browser.BrowsingMode
import silverpoetry.rainium.browser.WindowState
import silverpoetry.rainium.browser.BrowserCommand
import silverpoetry.rainium.browser.Toolbar
import silverpoetry.rainium.browser.ToolbarKind
import silverpoetry.rainium.chromium.SourceTabs
import silverpoetry.rainium.chromium.SourceViewport
import silverpoetry.rainium.feature.search.SearchModel
import silverpoetry.rainium.local.*
import silverpoetry.rainium.window.BrowserActions

/** Single editable window, bound to Chromium as soon as the profile is ready. */
class SourceWindow(private val host: ComponentActivity, private val source: SourceTabs,
                   nativePane: FrameLayout, private val launch: SourceLaunch, notices: Int) : AutoCloseable {
    private var state by mutableStateOf(WindowState())
    private var mounted = false
    private var privateRecents: Boolean? = null
    private val root = host.noBackupFilesDir
    private val home = FileHome(root)
    // Keep an explicit home action next to the URL. Long-pressing the address
    // still refreshes. The live Forward animation only expands the history pair.
    private val toolbar = FileToolbar(root) { kind ->
        val bar = Toolbar.initial(kind)
        if (kind != ToolbarKind.PHONE) bar else bar.copy(dock = bar.dock.copy(
            slots = bar.dock.slots.map {
                if (it.command == BrowserCommand.REFRESH) it.copy(command = BrowserCommand.HOME) else it
            }))
    }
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
    private val preferences = host.browserOptions.apply {
        // A separate installation has no inherited appearance choice.
        val style = BrowserOption.MIUIX.key
        if (!contains(style)) edit { putBoolean(style, true) }
    }
    private val commands = BrowserActions(
        session, { state }, settings = null,
        diagnostics = { source.load("chrome://version/") },
        noticeResource = notices,
        openCredits = { source.load("chrome://credits/") },
        requestDefault = ::chooseDefault,
        returnToCaller = ::leaveExternal,
        bookmarks = profile.books, preferences = preferences,
        transfer = profile.transfer, appDecisions = LocalAppDecisions(host.applicationContext),
    )

    init {
        check(host.packageName in setOf(
            "silverpoetry.rainium.browser", "silverpoetry.rainium.source", "silverpoetry.rainium.review",
        ))
        session.dismissExtensions = commands::closeExtensionsMenu
        session.downloads.progress = commands::updateDownload
        session.downloads.published = { id ->
            if (host.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
                commands.offerDownload(id)
            }
        }
        session.start()
    }

    companion object {
        fun sharedText(raw: String): String? {
            if (raw.length > 8192) return null
            return raw.replace(Regex("[\\r\\n\\t]+"), " ").trim()
                .takeIf { it.isNotEmpty() && it.none(Char::isISOControl) }
        }
    }

    fun editSharedText(text: String) = commands.editSharedText(text)
    fun dismissOverlays() = commands.dismiss()

    private fun leaveExternal(): Boolean {
        if (commands.hasForegroundPanel() || state.fullscreen || state.webChoice != null ||
            state.repost != null || state.extensionPanel != null || state.documentCanGoBack) return false
        return source.leaveExternal()
    }

    private fun chooseDefault() {
        val intent = if (Build.VERSION.SDK_INT >= 29) {
            val roles = host.getSystemService(android.app.role.RoleManager::class.java)
            val role = android.app.role.RoleManager.ROLE_BROWSER
            if (roles != null && roles.isRoleAvailable(role) && !roles.isRoleHeld(role))
                roles.createRequestRoleIntent(role) else null
        } else null
        try {
            host.startActivity(intent ?: android.content.Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        } catch (_: android.content.ActivityNotFoundException) {
            android.widget.Toast.makeText(host, "请在系统设置中选择默认浏览器", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    private fun present(next: WindowState) {
        if (state.selected != next.selected) commands.dismissDownload()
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
            host.mediaController = it
        }
        frame.doOnPreDraw { launch.firstLayout(frame) }
        frame.requestApplyInsets()
    }

    fun setVisible(visible: Boolean) = session.setVisible(visible)

    fun stopped() = session.stopped()

    override fun close() {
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
