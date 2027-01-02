package silverpoetry.rainium.chromium

import android.graphics.Bitmap
import java.util.function.Consumer
import android.view.SurfaceView
import android.view.View
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.platform.BrowserViewport
import silverpoetry.rainium.platform.SiteIcons

/** Only OFFSETS requests continuous root-scroll IPC from Chromium. */
enum class ScrollTracking { OFF, GESTURES, OFFSETS }

/** Only this port crosses into GN. Chromium owns the profiles, tab models and navigation stack. */
interface VideoOutput : AutoCloseable {
    val view: View
    fun bind(done: Consumer<Boolean>)
    fun readBackdrop(done: Consumer<Bitmap?>)
    fun evaluate(script: String, done: Consumer<String?>)
}

interface SourceTabs {
    /** Chromium is the only publisher of Android media sessions. */
    fun publishPlayback(state: silverpoetry.rainium.platform.MediaPlaybackState?)
    fun videoOutput(address: String, id: Int): VideoOutput?
    fun attach(window: SourceViewport)
    fun detach()
    fun setActive(active: Boolean)
    fun trackScroll(tracking: ScrollTracking)
    fun isPageFlinging(): Boolean
    fun open(privateMode: Boolean, start: Boolean)
    fun select(key: Int)
    fun remove(key: Int): Boolean
    fun move(key: Int, position: Int): Boolean
    fun matches(key: Int, url: String): Boolean
    fun matchesCurrentSite(key: Int, url: String, privateMode: Boolean): Boolean
    fun goBack(): Boolean
    fun leaveExternal(): Boolean
    fun restoreCount(): Int
    fun restoreWindow()
    fun clearWindow()
    fun setRestoreEnabled(enabled: Boolean) {}
    fun goForward()
    fun reloadOrStop()
    fun home()
    fun load(url: String): Boolean
    fun desktop(key: Int, address: String, enabled: Boolean): Boolean
    fun transfer(id: String, command: DownloadCommand): Boolean
    fun download(key: Int, url: String): Boolean
    fun extensionInventory(): List<String> = emptyList()
    fun changeExtension(id: String, version: String, command: String): Boolean = false
    fun privateExtensions(): List<String>
    fun setPrivateAccess(id: String, version: String, enable: Boolean): Boolean
    fun matchesAction(key: Int, url: String): Boolean
    fun actions(): List<SourceAction>
    fun localFavicon(url: String, done: Consumer<Bitmap?>)
    fun actionIcon(id: String): Bitmap?
    fun invoke(id: String): Boolean
    fun popup(): View?
    fun closePopup()
    fun recent(): List<ClosedGroup>
    fun reopen(key: Long): Boolean
    fun forget()
    fun defaultDesktop(enabled: Boolean)
    fun darkPages(automatic: Boolean)
    fun suspendMedia(privateOnly: Boolean)
    fun profile(): SourceProfile?
    fun insetViewport(top: Int, bottom: Int, dock: Int)
    fun pixels(width: Int, height: Int, depth: Int, done: Consumer<Bitmap?>)
    fun visual(done: Consumer<Boolean>)
    fun confirmDocumentScroll(done: Consumer<Boolean>)
    fun edges(done: Consumer<IntArray?>)
    fun find(text: String, forward: Boolean): Boolean
    fun finishFind()
    fun defaultZoom(): Int
    fun setDefaultZoom(percent: Int): Boolean
    fun zoomExceptions(): Map<String, Int>
    fun setHostZoom(host: String, percent: Int): Boolean
    fun zoom(): Int
    fun zoomTo(percent: Int): Boolean
    fun currentCertificate(): ByteArray? = null
    fun addToDesktop(install: Boolean): Boolean = false
    fun printDocument(): Boolean
    fun pin(key: Int, pinned: Boolean): Boolean
    fun evaluatePage(address: String, script: String, done: Consumer<String?>)
    fun extensions(): Boolean
    fun storeState(id: String): Int
    fun installStoreFile(id: String, path: String, done: Consumer<String>): Boolean
    fun surface(): SurfaceView?
}

data class SourceAction(val id: String, val title: String, val revision: Long)

data class SourceTab(val key: Int, val privateMode: Boolean, val title: String, val url: String, val home: Boolean, val pinned: Boolean)

/** A tab ID is scoped to one live Chromium model. Never persist native IDs or history in private mode. */
class SourceViewport(
    override val view: View,
    private val tabs: SourceTabs,
    private val publish: (WindowState) -> Unit,
) : BrowserViewport {
    override val policy = NavigationPolicy.WEB
    override var historyStore: VisitHistory? = null
    var recordNavigation: (String) -> Boolean = { true }
    var sameSearch: (String, String) -> Boolean = { _, _ -> false }
    override var icons: SiteIcons? = null
    val downloads = SourceTransfers(tabs)
    private val ids = mutableMapOf<Int, TabInfo>()
    private val visits = mutableMapOf<Int, Visit>()
    private var state = WindowState()
    private var active = true
    private var closed = false
    private var scroll: ((Float, Boolean) -> Unit)? = null
    private var epoch = 0L
    private var edgeFrame: (() -> Unit)? = null

    private val painted = mutableSetOf<Int>()
    private val homeTransition = SourceHomeTransition()
    private val topColors = SourceTopColors()
    private var webTop = 0
    private val coverColor = SourceCover()
    private val pinnedColor = SourceCover()
    private var firstEdges: ViewportEdges? = null

    fun pageLoading(key: Int) {
        painted.remove(key)
        homeTransition.started(key)
    }
    fun pagePainted(key: Int) {
        if (!closed) painted.add(key)
    }

    fun pageCrashed(key: Int) {
        if (!closed && state.selected == ids[key]) homeTransition.committed(key, error = true)
    }

    fun pageFrame() {
        if (closed || !active || state.home) return
        firstEdges = null
        edgeFrame?.invoke()
    }
    private var matches: ((FindProgress) -> Unit)? = null
    private val transportErrors = setOf(-7, -21, -100, -101, -102, -103, -105, -106, -108, -109,
        -111, -115, -118, -130, -136, -137, -310, -324, -356)
    private val failures = mutableMapOf<Int, Pair<String, NetworkFailure>>()
    private val media = SourceMedia(tabs, policy) { video ->
        if (!closed && state.video != video) {
            state = state.copy(video = video)
            publish(state)
        }
    }

    var dismissExtensions: (() -> Unit)? = null
    fun closeExtensionsMenu() { if (!closed) dismissExtensions?.invoke() }
    fun mediaChanged() = media.detect()

    fun selection(owner: Int, request: WebSelection): Boolean {
        if (closed || !active || state.home || state.webChoice != null || state.repost != null ||
            state.extensionPanel != null || owner !in ids || state.selected != ids[owner]) return false
        state = state.copy(webSelection = request)
        publish(state)
        return true
    }

    fun hideSelection(request: WebSelection) {
        if (!closed && state.webSelection === request) {
            state = state.copy(webSelection = null)
            publish(state)
        }
    }

    fun menu(owner: Int, request: WebChoice): Boolean {
        if (closed || !active || state.webChoice != null || state.repost != null ||
            state.selected != ids[owner] || owner !in ids) return false
        state.webSelection?.dismiss()
        state = state.copy(webChoice = request)
        publish(state)
        return true
    }

    fun dismissMenu(request: WebChoice) {
        if (!closed && state.webChoice === request) {
            state = state.copy(webChoice = null)
            publish(state)
        }
    }

    fun prompt(owner: Int, request: BrowserPrompt): Boolean {
        if (closed || !active || state.repost != null || state.selected != ids[owner] || owner !in ids) return false
        state.webChoice?.cancel()
        state.webSelection?.dismiss()
        state = state.copy(repost = request)
        publish(state)
        return true
    }

    fun withdraw(request: BrowserPrompt) {
        if (!closed && state.repost === request) {
            state = state.copy(repost = null)
            publish(state)
        }
    }

    fun found(index: Int, count: Int, complete: Boolean) {
        if (active && count >= 0) matches?.invoke(FindProgress(index.coerceIn(0, count), count, complete))
    }

    private var initialHome: TabInfo? = null
    private var sessionRestoreAllowed = true

    /** The launcher owns one home before Chromium allocates its first tab.
     * Keep its identity when the native model arrives so the open IME and typed
     * query survive the handoff. No URL, profile, or web history is synthesized. */
    fun startHome(privateMode: Boolean = false) {
        check(state.selected == null && !closed)
        val home = TabInfo(TabId(), if (privateMode) BrowsingMode.PRIVATE else BrowsingMode.REGULAR)
        initialHome = home
        view.visibility = View.INVISIBLE
        state = WindowState(tabs = listOf(home), selected = home, home = true)
        publish(state)
    }

    override fun start() = tabs.attach(this)
    override fun close() {
        if (closed) return
        closed = true
        state.webSelection?.dismiss()
        homeTransition.cancel()
        state.repost?.answer(null, false)
        state.webChoice?.cancel()
        scroll = null
        edgeFrame = null
        finishFind()
        media.bind("", -1L)
        failures.clear()
        dismissExtensions = null
        tabs.detach()
        downloads.close()
        topColors.clear()
        ids.clear()
        visits.clear()
    }

    /** The old tab still owns the Android surface until the window commits
     * the loading backdrop. No delay for in-place navigation or a warm tab. */
    fun needsSurfaceHandoff(key: Int) = active && !closed && webTop > 0 &&
        !state.home && state.selected != null && key !in painted && key !in ids

    /** Called once per coalesced model change, never for a scroll offset. */
    fun update(rows: List<SourceTab>, key: Int, back: Boolean, forward: Boolean,
               loading: Boolean, desktop: Boolean?, security: Int, fullscreen: Boolean) {
        if (closed || !active) return
        val current = rows.firstOrNull { it.key == key } ?: return
        initialHome?.let { home ->
            if (current.home && current.privateMode == (home.mode == BrowsingMode.PRIVATE)) ids[key] = home
            initialHome = null
        }
        val keys = rows.mapTo(hashSetOf()) { it.key }
        if (ids.keys.retainAll(keys)) topColors.retain(ids.values)
        visits.keys.retainAll(keys)
        failures.keys.retainAll(keys)
        painted.retainAll(keys)
        val titles = mutableMapOf<TabId, String>()
        val origins = mutableMapOf<TabId, IconOrigin?>()
        val model = rows.map { row ->
            val mode = if (row.privateMode) BrowsingMode.PRIVATE else BrowsingMode.REGULAR
            val tab = ids[row.key]?.takeIf { it.mode == mode } ?: TabInfo(TabId(), mode).also { ids[row.key] = it }
            if (!row.home) {
                titles[tab.id] = row.title
                origins[tab.id] = IconOrigin.from(row.url)
            }
            tab
        }
        val selected = ids.getValue(key)
        if (selected != state.selected) {
            finishFind()
            epoch++
        }
        val address = if (current.home) "" else current.url
        val failure = failures[key]?.takeIf { it.first == address && security != 5 }?.second
        val document = address.takeIf { policy.accepts(it) && failure == null }.orEmpty()
        media.bind(document, epoch)
        val buttons = tabs.actions().map {
            ExtensionShortcut(it.id, it.title, selected.id, document, epoch, it.revision, key)
        }
        val panel = state.extensionPanel?.takeIf { old -> buttons.any { it.sameAction(old.shortcut) } }
        if (panel == null && state.extensionPanel != null) tabs.closePopup()
        val sameDocument = state.documentEpoch == epoch && state.selected == selected && !current.home
        if (state.selected != selected || !sameDocument && state.repost?.desktop != null)
            state.repost?.answer(null, false)
        if (!sameDocument) {
            state.webSelection?.dismiss()
            coverColor.reset()
            pinnedColor.reset()
            firstEdges = null
            state.webChoice?.cancel()
            edgeFrame = null
            syncScroll()
        }
        val keepHome = homeTransition.cover(key, state, selected,
            web = document.isNotEmpty() && security != 5 && !fullscreen, loading = loading,
            newSurface = key !in painted && selected !in state.tabs)
        val next = WindowState(
            webSelection = state.webSelection.takeIf { sameDocument },
            repost = state.repost, webChoice = state.webChoice,
            extensionActions = buttons, extensionActionsReady = true, extensionPanel = panel,
            video = media.current,
            pinned = rows.filter { it.pinned }.mapTo(mutableSetOf()) { ids.getValue(it.key).id },
            tabs = model, selected = selected, address = address,
            title = titles[selected.id].orEmpty(), titles = titles, origins = origins,
            home = current.home, canBack = back || !current.home, canForward = forward,
            documentCanGoBack = back, loading = loading && !current.home, desktop = desktop,
            awaitingFirstFrame = keepHome,
            firstFrameTopArgb = if (sameDocument) state.firstFrameTopArgb
                else topColors.get(selected, origins[selected.id]),
            showProgress = keepHome || loading && !current.home && key !in painted,
            restorableTabs = when {
                !sessionRestoreAllowed || current.privateMode -> 0
                keepHome && state.selected == selected -> state.restorableTabs
                current.home -> tabs.restoreCount()
                else -> 0
            },
            documentEpoch = epoch, fullscreen = fullscreen, extensionManager = address.startsWith("chrome://extensions/"),
            connection = connectionFor(address, security, failure?.problem), networkFailure = failure,
        )
        view.visibility = if (next.home || failure != null) View.INVISIBLE else View.VISIBLE
        if (state != next) {
            state = next
            publish(next)
        }
        if (keepHome) {
            val token = homeTransition.request(key, loading, key in painted) ?: return
            // The native surface must be attached and visible behind the home
            // while waiting. A replacement commit invalidates this exact token.
            tabs.visual { presented ->
                if (!active || closed || !state.awaitingFirstFrame || !homeTransition.owns(token)) return@visual
                if (!presented && state.loading) {
                    homeTransition.complete(token)
                    return@visual
                }
                // Hand off the home and the first confirmed edge together.
                // Bound an unresponsive renderer. A later frame can supply the tint.
                fun reveal(result: ViewportEdges?) {
                    if (!homeTransition.complete(token) || !active || closed || !state.awaitingFirstFrame) return
                    firstEdges = result
                    state = state.copy(awaitingFirstFrame = false, showProgress = false,
                        firstFrameTopArgb = result?.top ?: state.firstFrameTopArgb)
                    publish(state)
                }
                // Default browsing needs no top color to release the first frame.
                if (webTop == 0) return@visual reveal(null)
                // Only an opted-in page needs to confirm its top edge. A sticky or
                // gradient header may be a compositor frame behind the layout.
                val timeout = Runnable { reveal(null) }
                if (!view.postDelayed(timeout, 96L)) return@visual reveal(null)
                fun resolve(retry: Boolean) {
                    if (!homeTransition.owns(token) || !active || closed) return
                    queryEdges { result ->
                        if (!homeTransition.owns(token)) return@queryEdges
                        if (result == null && retry) {
                            view.postOnAnimation { resolve(false) }
                        } else {
                            view.removeCallbacks(timeout)
                            reveal(result)
                        }
                    }
                }
                resolve(true)
            }
        }
    }

    fun committed(key: Int, privateMode: Boolean, url: String, foreground: Boolean, error: Int, post: Boolean) {
        if (closed) return
        if (foreground) {
            finishFind()
            epoch++
            painted.remove(key)
            homeTransition.committed(key, error != 0)
        }
        val previousVisit = visits.remove(key)
        failures.remove(key)
        if (error != 0) {
            // Only replace ordinary transport failures. Certificate, enterprise, Safe
            // Browsing, form resubmission and unknown interstitials stay with Chromium.
            if (!post && policy.accepts(url) && error in transportErrors) {
                networkProblem(error)?.let { failures[key] = url to NetworkFailure(it, retryable = true, replacePage = true) }
            }
            return
        }
        if (privateMode || !recordNavigation(url)) return
        val next = Visit.create(url, BrowsingMode.REGULAR) ?: return
        // Search providers can commit a second URL with tracking parameters.
        // Match only the just-committed search in this tab, never other visits.
        val visit = if (previousVisit != null && next.time - previousVisit.time in 0..3000L &&
            previousVisit.host == next.host && sameSearch(previousVisit.url, next.url)) {
            next.copy(id = previousVisit.id, title = previousVisit.title)
        } else next
        visits[key] = visit
        historyStore?.record(visit)
    }

    fun titleChanged(key: Int, url: String, title: String) {
        val visit = visits[key] ?: return
        if (visit.url != url.substringBefore('#') || title.isBlank() || visit.title == title) return
        visits[key] = visit.copy(title = title)
        historyStore?.title(visit.id, title)
    }

    fun iconChanged(url: String, bitmap: Bitmap) {
        if (!closed && !bitmap.isRecycled) IconOrigin.from(url)?.let { icons?.record(it, bitmap) }
    }

    fun scrolled(y: Int, user: Boolean) {
        if (active && !state.home) scroll?.invoke(y.toFloat(), user)
    }

    private fun key(id: TabId) = ids.entries.firstOrNull { it.value.id == id }?.key
    override fun select(id: TabId) { key(id)?.let(tabs::select) }
    override fun selectDocument(id: TabId) = select(id)
    override fun matchesDocument(id: TabId, url: String) =
        key(id)?.let { ids[it]?.mode == BrowsingMode.REGULAR && tabs.matches(it, url) } == true
    override fun open(mode: BrowsingMode, start: Boolean) = tabs.open(mode == BrowsingMode.PRIVATE, start)
    override fun remove(id: TabId) { key(id)?.let(tabs::remove) }
    override fun removeTabs(ids: Set<TabId>): TabClosure {
        val before = if (ids.size == 1 && regular()) tabs.recent().firstOrNull()?.key else null
        val removed = ids.mapNotNull(::key).count(tabs::remove)
        val undo = if (removed == 1 && regular() && ids.size == 1) {
            tabs.recent().firstOrNull()?.takeIf { it.key != before && it.size == 1 }
        } else null
        return TabClosure(removed, undo)
    }
    override fun move(id: TabId, position: Int) = key(id)?.let { tabs.move(it, position) } == true
    override fun back(): Boolean {
        state.webSelection?.let { it.dismiss(); return true }
        state.webChoice?.let { it.cancel(); return true }
        state.repost?.let { it.answer(null, false); return true }
        if (state.extensionPanel != null) {
            tabs.closePopup()
            return true
        }
        if (tabs.goBack()) return true
        if (state.home) return false
        showHome()
        return true
    }
    override fun forward() = tabs.goForward()
    override fun showHome() = tabs.home()
    override fun reloadOrStop() = tabs.reloadOrStop()
    override fun requestDesktop(tab: TabId, address: String, enabled: Boolean) =
        key(tab)?.let { tabs.desktop(it, address, enabled) } == true
    override fun navigate(address: String) =
        active && !closed && policy.resolve(address)?.let { tabs.load(it.value) } == true
    override fun openExtensions() = state.selected?.mode == BrowsingMode.REGULAR && tabs.extensions()
    override fun openExtensionCatalog(catalog: ExtensionCatalog) = navigate(catalog.url)
    override fun storeState(id: String) = if (active && !closed) tabs.storeState(id) else -1
    override fun installStoreFile(id: String, path: String, done: (String) -> Unit): Boolean =
        active && !closed && tabs.installStoreFile(id, path) { done(it) }
    override fun setVisible(visible: Boolean) {
        if (closed || active == visible) return
        active = visible
        if (!visible) {
            state.webSelection?.dismiss()
            firstEdges = null
            homeTransition.cancel()
        }
        media.visible(visible)
        tabs.setActive(visible)
    }
    override fun observeScroll(listener: ((Float, Boolean) -> Unit)?) {
        if (closed) return
        scroll = listener
        syncScroll()
    }

    override fun confirmDocumentScroll(done: (Boolean) -> Unit) {
        if (!active || closed || state.home || scroll == null) return done(false)
        val owner = state.selected
        val document = state.documentEpoch
        tabs.confirmDocumentScroll { confirmed ->
            done(confirmed && active && !closed && !state.home && scroll != null &&
                owner == state.selected && document == state.documentEpoch)
        }
    }

    private fun syncScroll() {
        tabs.trackScroll(when {
            scroll != null -> ScrollTracking.OFFSETS
            edgeFrame != null -> ScrollTracking.GESTURES
            else -> ScrollTracking.OFF
        })
    }
    override fun isPageFlinging() = active && !closed && !state.home && scroll != null && tabs.isPageFlinging()
    override fun previewSurface() = if (active && !closed && !state.home) tabs.surface() else null
    override fun pageEdgeSurface() = previewSurface()

    override fun requestTabPreview(width: Int, height: Int, result: (Bitmap?) -> Unit): Boolean {
        if (!regular()) {
            result(null)
            return true
        }
        return requestPageBand(width, height, 0, result)
    }

    override fun requestPageBand(width: Int, height: Int, bottomPixels: Int, result: (Bitmap?) -> Unit): Boolean {
        val owner = state.selected
        val document = state.documentEpoch
        if (!active || closed || state.home || owner == null || state.networkFailure != null ||
            bottomPixels == -1 || bottomPixels < -8192 || width <= 0 || height <= 0) {
            result(null)
            return true
        }
        tabs.pixels(width, height, bottomPixels) { image ->
            if (active && !closed && owner == state.selected && document == state.documentEpoch && !state.home) {
                result(image)
            } else {
                image?.recycle()
                result(null)
            }
        }
        return true
    }
    override fun readViewportEdges(notify: (ViewportEdges?) -> Unit) {
        val first = firstEdges
        firstEdges = null
        if (first != null && active && !closed && !state.home) return notify(first)
        queryEdges(notify)
    }

    private fun queryEdges(notify: (ViewportEdges?) -> Unit) {
        val owner = state.selected
        val document = state.documentEpoch
        val address = state.address
        val width = view.width
        val height = view.height
        val top = webTop
        fun current() = active && !closed && owner != null && owner == state.selected &&
            document == state.documentEpoch && state.address == address && !state.home &&
            webTop == top && view.width == width && view.height == height
        if (!current()) return notify(null)
        fun deliver(edges: ViewportEdges) {
            if (owner == null || !current()) return notify(null)
            topColors.put(owner, state.origins[owner.id], edges.top)
            notify(edges)
        }
        tabs.edges { values ->
            if (!current() || values == null) return@edges notify(null)
            val layout = ViewportEdges.from(values) ?: return@edges notify(null)
            if (webTop == 0) return@edges deliver(layout)
            val palette = when (values[3] and 12) {
                4 -> coverColor
                8 -> pinnedColor
                else -> return@edges deliver(layout)
            }
            palette.resolve(width, height, layout.top, !state.loading, read = { report ->
                tabs.pixels(SourceCover.WIDTH, SourceCover.HEIGHT, -1) { bitmap ->
                    val band = try {
                        if (current() && bitmap != null && bitmap.width == SourceCover.WIDTH &&
                            bitmap.height == SourceCover.HEIGHT) {
                            val pixels = IntArray(SourceCover.WIDTH * SourceCover.HEIGHT)
                            bitmap.getPixels(pixels, 0, SourceCover.WIDTH, 0, 0, SourceCover.WIDTH, SourceCover.HEIGHT)
                            pixels
                        } else null
                    } finally {
                        bitmap?.recycle()
                    }
                    report(band)
                }
            }) { color ->
                if (color == null) notify(null) else deliver(layout.copy(top = color))
            }
        }
    }

    override fun setViewportInsets(top: Int, bottom: Int, dock: Int) {
        if (closed) return
        val next = top.coerceAtLeast(0)
        if (webTop != next) {
            webTop = next
            firstEdges = null
            coverColor.reset()
            pinnedColor.reset()
        }
        tabs.insetViewport(webTop, bottom.coerceAtLeast(0),
            dock.coerceIn(0, bottom.coerceAtLeast(0)))
    }
    override fun observeEdgeFrames(listener: () -> Unit): AutoCloseable {
        if (closed) return AutoCloseable {}
        edgeFrame = listener
        syncScroll()
        return AutoCloseable {
            if (edgeFrame === listener) {
                edgeFrame = null
                syncScroll()
            }
        }
    }

    override fun restoreSession() {
        if (regular() && state.home && state.restorableTabs > 0) tabs.restoreWindow()
    }
    override fun dismissSessionRestore() {
        if (regular() && state.home && state.restorableTabs > 0) tabs.clearWindow()
    }
    override fun allowSessionRestore(enabled: Boolean) {
        if (closed) return
        val changed = sessionRestoreAllowed != enabled
        sessionRestoreAllowed = enabled
        tabs.setRestoreEnabled(enabled)
        if (changed && !enabled && state.restorableTabs > 0) {
            state = state.copy(restorableTabs = 0)
            publish(state)
        }
    }
    override fun pin(id: TabId, value: Boolean) = key(id)?.let { tabs.pin(it, value) } == true
    override fun recentlyClosed() = if (regular()) tabs.recent() else emptyList()
    override fun reopen(key: Long) = regular() && tabs.reopen(key)
    override fun forgetClosed(since: Long) {
        // An unopened native checkpoint is opaque. Never restore a navigation
        // after erasure. Only the live Chromium history supports a time filter.
        if (regular()) {
            tabs.clearWindow()
            if (since == 0L) tabs.forget()
        }
    }
    private fun regular() = !closed && active && state.selected?.mode == BrowsingMode.REGULAR
    private var data: SourceData? = null
    override fun browsingData(): BrowsingData? {
        if (!regular()) return null
        return data ?: tabs.profile()?.let { SourceData(it, ::regular).also { result -> data = result } }
    }
    override fun findOnPage(query: String, forward: Boolean, report: (FindProgress) -> Unit): Boolean {
        if (!active || !PageReading.accepts(query)) return false
        matches = report
        if (tabs.find(query, forward)) return true
        finishFind()
        return false
    }
    override fun finishFind() {
        matches = null
        tabs.finishFind()
    }
    override fun defaultZoom() = tabs.defaultZoom().takeIf { it > 0 }
    override fun setDefaultZoom(percent: Int) =
        percent in PageReading.MIN_ZOOM..PageReading.MAX_ZOOM && tabs.setDefaultZoom(percent)
    override fun zoomExceptions() = tabs.zoomExceptions()
    override fun setHostZoom(host: String, percent: Int) =
        host.isNotBlank() && percent in PageReading.MIN_ZOOM..PageReading.MAX_ZOOM && tabs.setHostZoom(host, percent)
    override fun pageZoom(): Int? = tabs.zoom().takeIf { it > 0 }
    override fun setPageZoom(percent: Int) =
        percent in PageReading.MIN_ZOOM..PageReading.MAX_ZOOM && tabs.zoomTo(percent)
    override fun listVideos(result: (List<VideoChoice>) -> Unit) = media.list(result)
    override fun chooseVideo(choice: VideoChoice, result: (PageVideo?) -> Unit) = media.choose(choice, result)
    override fun defaultDesktop(enabled: Boolean) = tabs.defaultDesktop(enabled)
    override fun enableVideoAssist(enabled: Boolean) = media.enable(enabled)
    override fun webAppearance(appearance: WebAppearance) = tabs.darkPages(appearance.automatic)
    private var allowBackgroundMedia = true
    override fun backgroundMediaPlayback(enabled: Boolean) {
        allowBackgroundMedia = enabled
    }
    fun backgroundVideoOutput(): VideoOutput? = media.playingOutput.takeIf {
        !closed && allowBackgroundMedia && state.selected?.mode == BrowsingMode.REGULAR
    }

    fun stopped() {
        if (!closed) tabs.suspendMedia(privateOnly = allowBackgroundMedia)
    }
    override fun certificateSource(request: CertificateWarning): CertificateSource? = null
    override fun respondToCertificate(request: CertificateWarning, action: CertificateWarning.Action) {}
    override fun transfers(): WebTransfers = downloads

    override fun manualDownloads(owner: TabInfo): DownloadSource? {
        val id = key(owner.id) ?: return null
        if (owner != state.selected || owner.mode != BrowsingMode.REGULAR) return null
        return object : DownloadSource {
            private var finished = false
            override fun enqueue(address: String): Boolean {
                if (finished || closed || !active || owner != state.selected) return false
                val url = policy.resolve(address) ?: return false
                return tabs.download(id, url.value).also { finished = it }
            }
            override fun close() { finished = true }
        }
    }
    override fun siteCertificate(key: SiteKey, address: String): CertificateSource? {
        if (!matchesSite(key) || address != state.address || !address.startsWith("https://")) return null
        val encoded = tabs.currentCertificate() ?: return null
        return CertificateSource { CertificateInfo.decode(encoded) }
    }
    override fun addToDesktop(key: SiteKey, install: Boolean) = regular() &&
        SiteKey.from(state.selected, state.address, policy) == key && tabs.addToDesktop(install)

    override fun printPage(key: SiteKey) =
        SiteKey.from(state.selected, state.address, policy) == key && tabs.printDocument()
    private fun matchesSite(key: SiteKey) = active && !closed && !state.home &&
        SiteKey.from(state.selected, state.address, policy) == key &&
        tabs.matchesCurrentSite(key(key.tab.id) ?: -1, state.address, key.tab.mode == BrowsingMode.PRIVATE)

    override fun siteAction(key: SiteKey, action: SiteAction, result: (SiteActionResult) -> Unit) {
        if (!matchesSite(key)) return result(SiteActionResult.STALE)
        when (action) {
            SiteAction.ClearData -> {
                val data = browsingData() ?: return result(SiteActionResult.DENIED)
                val host = java.net.URI(key.origin).host
                data.listSites { list ->
                    if (!matchesSite(key)) return@listSites result(SiteActionResult.STALE)
                    if (list == null) return@listSites result(SiteActionResult.FAILED)
                    val target = list.firstOrNull { it.host == host } ?: return@listSites result(SiteActionResult.SUBMITTED)
                    data.clearSite(target) {
                        result(if (it == ClearingResult.FINISHED) SiteActionResult.SUBMITTED else SiteActionResult.FAILED)
                    }
                }
            }
            SiteAction.StopCapture -> result(SiteActionResult.DENIED)
            is SiteAction.Allow -> {
                if (!action.feature.permission || state.connection != Connection.ENCRYPTED)
                    return result(SiteActionResult.DENIED)
                val values = tabs.profile()?.settings(state.address, action.feature, SiteRule.ALLOW)
                result(if (values?.get(action.feature)?.enabled == true) SiteActionResult.FINISHED
                    else SiteActionResult.DENIED)
            }
        }
    }

    override fun siteControls(key: SiteKey, change: Pair<SiteFeature, SiteRule>?): SiteControls? {
        if (!matchesSite(key) || change?.first?.permission == true && change.second == SiteRule.ALLOW) return null
        val values = tabs.profile()?.settings(state.address, change?.first, change?.second) ?: return null
        return SiteControls(key, values, state.connection, state.networkFailure?.problem)
    }
    override fun controlVideo(video: PageVideo, action: VideoAction) = media.control(video, action)
    override fun documentPlayer(video: PageVideo) = media.player(video)
    override fun handoff(video: PageVideo) = media.handoff(video)
    override fun extensionInventory() = if (!active || closed) null else
        silverpoetry.rainium.browser.ExtensionInventory.decode(tabs.extensionInventory(), privateExtensions())

    override fun allowPrivateExtensions(allow: Boolean) = active && !closed &&
        tabs.changeExtension("", "", if (allow) "allow" else "deny")

    override fun changeExtension(item: PrivateExtension, action: silverpoetry.rainium.browser.ExtensionChange) =
        active && !closed && state.selected?.mode == BrowsingMode.REGULAR &&
            tabs.changeExtension(item.id, item.version, action.wire)

    override fun privateExtensions() =
        if (closed || !active) emptyList() else PrivateExtension.decode(tabs.privateExtensions())

    override fun setPrivateAccess(item: PrivateExtension, enable: Boolean) =
        !closed && active && item.canChange &&
            tabs.setPrivateAccess(item.id, item.version, enable)

    override fun extensionShortcuts() = state.extensionActions

    override fun invokeExtension(shortcut: ExtensionShortcut): ExtensionInvocation {
        if (!active || closed || state.extensionActions.none { it.sameAction(shortcut) } ||
            !tabs.matchesAction(shortcut.pageInstance, shortcut.address) || !tabs.invoke(shortcut.id)) {
            return ExtensionInvocation.REJECTED
        }
        return if (state.extensionPanel != null) ExtensionInvocation.OPENED_PANEL else ExtensionInvocation.DISPATCHED
    }

    fun openPanel(id: String): Boolean {
        if (closed || !active) return false
        val item = state.extensionActions.find { it.id == id && it.executable } ?: return false
        if (!tabs.matchesAction(item.pageInstance, item.address)) return false
        updatePanel(ExtensionPanel(item, java.util.UUID.randomUUID(), item.label, loading = true))
        return true
    }

    fun panelSize(widthPx: Int, heightPx: Int) {
        state.extensionPanel?.let { updatePanel(it.resized(widthPx, heightPx)) }
    }

    fun panelLoaded() {
        state.extensionPanel?.let { updatePanel(it.copy(loading = false)) }
    }

    fun dismissPanel() = updatePanel(null)
    private fun updatePanel(next: ExtensionPanel?) {
        if (closed || state.extensionPanel == next) return
        state = state.copy(extensionPanel = next)
        publish(state)
    }

    override fun extensionView(panel: ExtensionPanel): View? =
        if (panel.instance == state.extensionPanel?.instance) tabs.popup() else null
    override fun extensionIcon(shortcut: ExtensionShortcut): Bitmap? =
        if (!closed && state.extensionActions.contains(shortcut)) tabs.actionIcon(shortcut.id) else null
}
