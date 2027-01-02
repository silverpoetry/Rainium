package silverpoetry.rainium.browser

enum class PageFailure { RELOADABLE, RETURN_ONLY }

/** Transient website write. Do not persist, log, or include this text in state dumps. */
class CopyProposal(val text: String, val finish: (Boolean) -> Unit)

data class WindowState(
    val tabs: List<TabInfo> = emptyList(),
    val selected: TabInfo? = null,
    val address: String = "",
    val title: String = "",
    val canBack: Boolean = false,
    val canForward: Boolean = false,
    val loading: Boolean = false,
    val fullscreen: Boolean = false,
    val desktop: Boolean? = null,
    val titles: Map<TabId, String> = emptyMap(),
    val pinned: Set<TabId> = emptySet(),
    val highlighted: Set<TabId> = emptySet(),
    val origins: Map<TabId, IconOrigin?> = emptyMap(),
    val home: Boolean = false,
    val restorableTabs: Int = 0,
    val failure: PageFailure? = null,
    val startupIssue: BrowserFault? = null,
    val sessionIssue: SessionIssue? = null,
    val video: PageVideo? = null,
    val extensionManager: Boolean = false,
    val extensionActions: List<ExtensionShortcut> = emptyList(),
    val extensionActionsReady: Boolean = false,
    val extensionPanel: ExtensionPanel? = null,
    val awaitingFirstFrame: Boolean = false,
    val documentEpoch: Long = 0,
    val failedInitialAddress: String? = null,
    val documentCanGoBack: Boolean = false,
    /** User-visible navigation ends at paint. Subresources may still be loading. */
    val showProgress: Boolean = loading,
    val repost: BrowserPrompt? = null,
    val copyProposal: CopyProposal? = null,
    val capture: CaptureState = CaptureState(),
    val webChoice: WebChoice? = null,
    val webSelection: WebSelection? = null,
    val networkFailure: NetworkFailure? = null,
    val certificateWarning: CertificateWarning? = null,
    val connection: Connection = Connection.UNKNOWN,
    /** Invalidate sampled edge colors and stale previews without reloading the document. */
    val appearanceRevision: Int = 0,
    /** Transient color from the current document's first visible buffer. Never persisted. */
    val firstFrameTopArgb: Int? = null,
)

/** A transient action identity owned by the originating document. Never part of session state. */
data class ExtensionPanel(
    val shortcut: ExtensionShortcut, val instance: java.util.UUID, val title: String, val loading: Boolean,
    /** Native auto-resize reports both axes together, in physical pixels after conversion. */
    val contentWidth: Int? = null,
    val contentHeight: Int? = null,
) {
    fun resized(width: Int, height: Int): ExtensionPanel =
        if (width <= 0 || height <= 0 || width == contentWidth && height == contentHeight) this
        else copy(contentWidth = width, contentHeight = height)
}

/** DISPATCHED means the engine received the click. Only the extension knows its asynchronous outcome. */
enum class ExtensionInvocation { REJECTED, DISPATCHED, OPENED_PANEL }

/** Toolbar membership belongs to the regular profile. Only an action bound to
 * a live, committed document may be dispatched. Icons are presentation data. */
data class ExtensionShortcut(
    val id: String, val title: String, val owner: TabId, val address: String,
    val document: Long = 0, val iconRevision: Long = 0,
    val pageInstance: Int = 0,
) {
    val executable get() = address.isNotEmpty()
    val label: String = title.substringBefore(" - ").substringBefore(" | ").trim().takeIf { it.length >= 2 } ?: title
    /** A repaint can change the icon or title while a popup remains open.
     * A reload at an identical URL must not inherit the previous document's popup. */
    fun sameAction(other: ExtensionShortcut): Boolean = executable && other.executable &&
        id == other.id && owner == other.owner && pageInstance == other.pageInstance &&
        document == other.document && address == other.address

    override fun toString() = "ExtensionShortcut(executable=$executable)"
}

data class VideoChoice(val key: java.util.UUID, val index: Int, val title: String,
    val seconds: Int?, val playing: Boolean)

/** Implementations must make every capability explicit, including lifecycle and failure paths. */
interface BrowserWindow : AutoCloseable {
    /** User-initiated operations bound to the committed document. No script execution. */
    fun findOnPage(query: String, forward: Boolean, report: (FindProgress) -> Unit): Boolean
    fun finishFind()
    fun defaultZoom(): Int?
    fun setDefaultZoom(percent: Int): Boolean
    /** Regular profile only. Empty for off-the-record sessions. */
    fun zoomExceptions(): Map<String, Int>
    fun setHostZoom(host: String, percent: Int): Boolean
    fun pageZoom(): Int?
    fun setPageZoom(percent: Int): Boolean
    fun listVideos(result: (List<VideoChoice>) -> Unit)
    fun chooseVideo(choice: VideoChoice, result: (PageVideo?) -> Unit)
    val policy: NavigationPolicy
    var historyStore: VisitHistory?
    fun start()
    fun open(mode: BrowsingMode, start: Boolean = true)
    fun restoreSession()
    fun dismissSessionRestore() {}
    fun allowSessionRestore(enabled: Boolean) {}
    fun select(id: TabId)
    /** Exact, in-memory comparison only. Never expose background URLs in the UI snapshot. */
    fun matchesDocument(id: TabId, url: String): Boolean
    fun selectDocument(id: TabId)
    fun remove(id: TabId)
    fun removeTabs(ids: Set<TabId>): TabClosure
    fun pin(id: TabId, value: Boolean): Boolean
    fun move(id: TabId, position: Int): Boolean
    fun recentlyClosed(): List<ClosedGroup>
    fun reopen(key: Long): Boolean
    fun forgetClosed(since: Long = 0)
    fun browsingData(): BrowsingData?
    fun back(): Boolean
    fun forward()
    fun reloadOrStop()
    fun defaultDesktop(enabled: Boolean)
    fun enableVideoAssist(enabled: Boolean)
    fun webAppearance(appearance: WebAppearance)
    fun backgroundMediaPlayback(enabled: Boolean)
    fun requestDesktop(tab: TabId, address: String, enabled: Boolean): Boolean
    fun certificateSource(request: CertificateWarning): CertificateSource?
    fun respondToCertificate(request: CertificateWarning, action: CertificateWarning.Action)
    fun showHome()
    fun transfers(): WebTransfers?
    fun manualDownloads(owner: TabInfo): DownloadSource?
    fun siteCertificate(key: SiteKey, address: String): CertificateSource? = null
    fun addToDesktop(key: SiteKey, install: Boolean): Boolean = false
    fun printPage(key: SiteKey): Boolean
    fun siteAction(key: SiteKey, action: SiteAction, result: (SiteActionResult) -> Unit)
    fun siteControls(key: SiteKey, change: Pair<SiteFeature, SiteRule>? = null): SiteControls?
    /** Submit a validated destination to the current tab on the UI thread. */
    fun navigate(address: String): Boolean
    fun setVisible(visible: Boolean)
    fun observeScroll(listener: ((Float, Boolean) -> Unit)?)
    /** A root offset may belong to a descendant with its own paint clip. */
    fun confirmDocumentScroll(done: (Boolean) -> Unit)
    fun controlVideo(video: PageVideo, action: VideoAction): Boolean
    fun documentPlayer(video: PageVideo): DocumentPlayer?
    fun handoff(video: PageVideo): VideoHandoff?
    fun openExtensions(): Boolean
    fun openExtensionCatalog(catalog: ExtensionCatalog): Boolean
    fun extensionShortcuts(): List<ExtensionShortcut>
    fun invokeExtension(shortcut: ExtensionShortcut): ExtensionInvocation
}
