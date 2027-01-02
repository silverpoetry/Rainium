package silverpoetry.rainium.browser

/** UI thread only. Implementations must not start a renderer just to describe an inactive page. */
interface WindowPage : AutoCloseable {
    val history: HomeHistory
    val canGoBack: Boolean
    val canGoForward: Boolean
    fun goBack(): Boolean
    fun goForward()
    fun show(active: Boolean)
    fun updateVisibility()
    fun loadStartDocument()
    fun snapshot(): WindowSession.Tab?
    val resident: Boolean
    fun suspendIfSafe(): Boolean
}

interface SessionRepository {
    fun read(deliver: (WindowSession?) -> Unit)
    fun write(session: WindowSession?)
}

/** Owns tab choice, startup privacy and the regular session budget across engine hosts. */
class WindowCoordinator<T : WindowPage>(
    private val storage: SessionRepository?,
    private val create: (BrowsingMode, WindowSession.Tab?) -> T,
) : AutoCloseable {
    private enum class Phase { NEW, READING, READY, CLOSED }
    private var phase = Phase.NEW
    // Previous sessions are data, never live tabs until the user accepts the offer.
    private var pendingSession: WindowSession? = null
    private var restoreAllowed = true
    val restorableTabs: Int get() = if (restoreAllowed && ready && selected?.mode == BrowsingMode.REGULAR &&
        current?.history?.position == HomeHistory.Position.EMPTY) pendingSession?.tabs?.size ?: 0 else 0

    private var regularSelection: TabId? = null
    private val tabs = TabStore({ create(it, null) }) { page, active ->
        if (active && selected?.mode == BrowsingMode.REGULAR) regularSelection = selected?.id
        page.show(active)
    }
    val ready get() = phase == Phase.READY
    val current: T? get() = tabs.current
    val selected: TabInfo? get() = tabs.selected
    private val hasOpener get() = selected?.let { tabs.liveOpener(it.id) } != null
    fun allTabs() = tabs.allTabs()
    fun regularMatches(id: TabId, matches: (T) -> Boolean) = tabs.regularMatches(id, matches)
    fun <R> snapshot(read: (T) -> R) = tabs.snapshot(read)

    fun start(onReady: () -> Unit) {
        check(phase == Phase.NEW)
        phase = Phase.READING
        fun begin(saved: WindowSession?) {
            if (phase != Phase.READING) return
            pendingSession = if (restoreAllowed) saved?.takeIf { session -> session.tabs.any { it.state.isNotEmpty() } } else null
            phase = Phase.READY
            open(BrowsingMode.REGULAR)
            onReady()
        }
        if (storage == null) begin(null) else storage.read(::begin)
    }

    fun restoreSession(): Boolean {
        val saved = pendingSession ?: return false
        if (restorableTabs == 0) return false
        val placeholder = checkNotNull(selected).id
        pendingSession = null
        val ids = saved.tabs.mapIndexed { index, savedTab ->
            tabs.restoreRegular(create(BrowsingMode.REGULAR, savedTab), pinned = index < saved.pinnedCount)
        }
        // The user explicitly chose to resume browsing. A document covered by
        // Home has no native home entry, so selecting its tab alone still shows
        // the launcher and makes restoration look like a no-op. Keep any blank
        // tabs, but foreground a real page and do not load other tabs yet.
        val active = if (saved.tabs[saved.selected].state.isNotEmpty()) saved.selected
            else saved.tabs.indexOfLast { it.state.isNotEmpty() }
        tabs.select(ids[active])
        revealDocument()
        tabs.remove(placeholder)
        return true
    }

    fun dismissSessionRestore(): Boolean {
        if (pendingSession == null) return false
        pendingSession = null
        storage?.write(null)
        return true
    }

    fun allowSessionRestore(enabled: Boolean) {
        if (restoreAllowed == enabled) return
        restoreAllowed = enabled
        if (!enabled) {
            pendingSession = null
            storage?.write(null)
        }
    }

    fun open(mode: BrowsingMode) {
        if (storage == null && phase == Phase.NEW) phase = Phase.READY
        if (!ready) return
        tabs.open(mode)
        startPage(checkNotNull(current))
    }

    fun showHome() {
        if (!ready) return
        val page = current
        if (page == null) open(BrowsingMode.REGULAR) else startPage(page)
    }

    private fun startPage(page: T) {
        if (!page.history.enabled) return page.loadStartDocument()
        page.history.home()
        page.updateVisibility()
    }

    fun select(id: TabId): Boolean = tabs.select(id)

    fun selectDocument(id: TabId): Boolean {
        val mode = selected?.mode ?: return false
        if (tabs.tabs(mode).none { it.id == id } || !tabs.select(id)) return false
        revealDocument()
        return true
    }

    private fun revealDocument() {
        val tab = current ?: return
        if (tab.history.reveal()) tab.updateVisibility()
    }

    val canBack get() = current?.let { page ->
        page.history.hasPrevious || (!page.history.onHome && (page.canGoBack || hasOpener))
    } == true

    val canForward get() = current?.let { page ->
        if (page.history.onHome) page.history.hasNext else page.canGoForward
    } == true

    /** A hidden document must never receive navigation intended for the local home. */
    fun back(): Boolean {
        val page = current ?: return false
        if (!page.history.onHome) {
            if (page.goBack()) return true
            if (hasOpener) return tabs.closeChild(page)
        }
        if (!page.history.back()) return false
        page.updateVisibility()
        return true
    }

    fun forward(): Boolean {
        val page = current ?: return false
        if (page.history.onHome) {
            if (!page.history.forward()) return false
            page.updateVisibility()
        } else {
            if (!page.canGoForward) return false
            page.goForward()
        }
        return true
    }

    private val recent = ClosedTabs<T>()
    val recentlyClosed get() = recent.summaries
    val pinnedIds get() = tabs.pinnedIds
    fun page(id: TabId) = tabs.page(id)
    fun identify(page: T) = tabs.identify(page)
    fun pin(id: TabId, value: Boolean): Boolean {
        if (!regularMatches(id) { true }) return false
        return tabs.isPinned(id) == value || tabs.place(id, -1, value)
    }
    fun move(id: TabId, index: Int) = index >= 0 && tabs.place(id, index)

    fun remove(id: TabId) = removeMany(setOf(id)).count > 0

    /** All requested tabs must still belong to the same mode; never close by a stale index. */
    fun removeMany(ids: Set<TabId>, remember: Boolean = true, replaceLast: Boolean = false): TabClosure {
        if (!ready || ids.isEmpty()) return TabClosure(0)
        val members = allTabs().filter { it.id in ids }
        if (members.size != ids.size || members.any { it.mode != members.first().mode }) return TabClosure(0)
        val undo = if (remember && members.first().mode == BrowsingMode.REGULAR) recent.capture(tabs, ids) else null
        check(tabs.remove(ids))
        if (replaceLast && current == null) {
            val remaining = tabs.tabs(BrowsingMode.REGULAR)
            val target = remaining.firstOrNull { it.id == regularSelection } ?: remaining.firstOrNull()
            if (target != null) tabs.select(target.id)
            else {
                open(BrowsingMode.REGULAR)
                if (undo != null) recent.setPlaceholder(undo, checkNotNull(selected).id)
            }
        }
        return TabClosure(ids.size, undo)
    }

    fun reopen(key: Long): Boolean {
        if (!ready || !recent.restore(key, tabs) { create(BrowsingMode.REGULAR, it) }) return false
        revealDocument()
        return true
    }

    /** Runs synchronously. Do not retain a native deletion predicate or revive a tab. */
    fun filterSavedHistory(rewrite: (WindowSession.Tab) -> WindowSession.Tab) {
        pendingSession?.let { old ->
            val updated = WindowSession(old.tabs.map(rewrite), old.selected, old.pinnedCount)
            pendingSession = updated.takeIf { session -> session.tabs.any { it.state.isNotEmpty() } }
            storage?.write(pendingSession)
        }
        recent.rewrite(rewrite)
    }

    fun forgetClosed(since: Long = 0) = recent.forget(since)

    fun opener(id: TabId) = tabs.liveOpener(id)

    /** Insert a pre-initialized engine document without starting another renderer or reissuing its URL. */
    fun adoptRegular(page: T, opener: TabId?, position: Int, pin: Boolean, activate: Boolean): TabId? {
        if (!ready || selected?.mode != BrowsingMode.REGULAR || identify(page) != null) return null
        if (opener != null && !regularMatches(opener) { true }) return null
        val id = tabs.restoreRegular(page, position, pin, opener)
        if (activate) tabs.select(id)
        return id
    }

    fun openChild(source: T, page: T, background: Boolean) = tabs.openChild(source, page, background)
    fun closeChild(page: T) = tabs.closeChild(page)

    /** Reclaim oldest independent pages first. A protected page may exceed the target. */
    fun trim(keepBackground: Int): Int = trim(keepBackground, foreground = false)

    /** At most one idle document per foreground maintenance turn. Pinned pages are
     * only candidates when the system has asked for memory, never while browsing. */
    fun releaseOneIdle(keepBackground: Int) = trim(keepBackground, foreground = true) != 0

    private fun trim(keepBackground: Int, foreground: Boolean): Int {
        require(keepBackground >= 0)
        if (!ready) return 0
        val idle = tabs.idleRegularPages(keepPinned = foreground).filter { it.resident }
        var released = 0
        for (page in idle) {
            if (idle.size - released <= keepBackground) break
            if (page.suspendIfSafe()) {
                released++
                if (foreground) break
            }
        }
        return released
    }

    fun save() {
        if (!ready || storage == null) return
        if (!restoreAllowed) {
            pendingSession = null
            storage.write(null)
            return
        }
        val regular = tabs.tabs(BrowsingMode.REGULAR)
        if (regular.isEmpty()) {
            if (pendingSession == null) storage.write(null)
            return
        }
        val active = regular.indexOfFirst { it.id == regularSelection }.coerceAtLeast(0)
        val pages = tabs.snapshot { it }
        var remaining = WindowSession.MAX_HISTORY
        val saved = linkedMapOf<Int, WindowSession.Tab>()
        for (index in sequenceOf(active) + regular.indices.asSequence().filter { it != active }) {
            if (saved.size >= WindowSession.MAX_TABS) break
            val tab = pages.getValue(regular[index].id).snapshot() ?: continue
            if (tab.state.size > remaining) continue
            remaining -= tab.state.size
            saved[index] = tab
        }
        if (saved.isEmpty()) return
        // A startup checkpoint, backgrounding or private-only use must not erase the offer.
        if (pendingSession != null && saved.values.none { it.state.isNotEmpty() }) return
        pendingSession = null
        val order = saved.keys.sorted()
        storage.write(WindowSession(order.map(saved::getValue), order.indexOf(active).coerceAtLeast(0),
            pinnedCount = order.count { tabs.isPinned(regular[it].id) }))
    }

    override fun close() {
        recent.forget()
        pendingSession = null
        phase = Phase.CLOSED
        tabs.close()
    }
}
