package silverpoetry.rainium.chromium

import android.graphics.Bitmap
import java.util.function.Consumer
import silverpoetry.rainium.browser.*

/**
 * Main-thread port used while the local launcher and the first native tab are
 * starting concurrently. The real tab owns every document operation. A command
 * received on the local home before the profile exists is replayed only once,
 * after binding that same home, and is discarded if its Activity goes away.
 */
class SourceLaunchTabs(val initialPrivate: Boolean = false) : SourceTabs {
    private var live: SourceTabs? = null
    private var viewport: SourceViewport? = null
    private var active = true
    private var desktop: Boolean? = null
    private var dark: Boolean? = null
    private var restoreEnabled: Boolean? = null
    private var launchZoom: Int? = null
    private var topInset = 0
    private var inset = 0
    private var underlay = 0
    private var tracking = ScrollTracking.OFF
    private val pending = ArrayDeque<(SourceTabs) -> Unit>()

    override fun attach(window: SourceViewport) {
        viewport = window
        window.startHome(initialPrivate)
    }

    fun bind(source: SourceTabs) {
        check(live == null)
        live = source
        source.attach(checkNotNull(viewport))
        source.setActive(active)
        source.trackScroll(tracking)
        source.insetViewport(topInset, inset, underlay)
    }

    fun ready() {
        val target = live ?: return
        launchZoom?.let(target::setDefaultZoom)
        launchZoom = null
        desktop?.let(target::defaultDesktop)
        dark?.let(target::darkPages)
        restoreEnabled?.let(target::setRestoreEnabled)
        while (pending.isNotEmpty()) pending.removeFirst()(target)
    }

    override fun detach() {
        viewport = null
        pending.clear()
        live?.detach()
        live = null
    }

    private fun send(block: (SourceTabs) -> Unit) {
        val target = live
        if (target != null) block(target) else if (viewport != null) pending.addLast(block)
    }

    override fun publishPlayback(state: silverpoetry.rainium.platform.MediaPlaybackState?) {
        live?.publishPlayback(state)
    }
    override fun videoOutput(address: String, id: Int) = live?.videoOutput(address, id)
    override fun load(url: String): Boolean {
        live?.let { return it.load(url) }
        if (viewport == null) return false
        send { it.load(url) }
        return true
    }
    override fun localFavicon(url: String, done: Consumer<Bitmap?>) = send { it.localFavicon(url, done) }
    override fun open(privateMode: Boolean, start: Boolean) = send { it.open(privateMode, start) }
    override fun storeState(id: String) = live?.storeState(id) ?: -1
    override fun installStoreFile(id: String, path: String, done: Consumer<String>) =
        live?.installStoreFile(id, path, done) ?: false
    override fun extensions(): Boolean {
        live?.let { return it.extensions() }
        send { it.extensions() }
        return viewport != null
    }
    override fun defaultDesktop(enabled: Boolean) { desktop = enabled; live?.defaultDesktop(enabled) }
    override fun darkPages(automatic: Boolean) { dark = automatic; live?.darkPages(automatic) }
    override fun setActive(active: Boolean) { this.active = active; live?.setActive(active) }
    override fun isPageFlinging() = live?.isPageFlinging() == true
    override fun trackScroll(tracking: ScrollTracking) {
        this.tracking = tracking
        live?.trackScroll(tracking)
    }
    override fun insetViewport(top: Int, bottom: Int, dock: Int) {
        topInset = top
        inset = bottom
        underlay = dock
        live?.insetViewport(top, bottom, dock)
    }

    // There is no web surface, previous page, download or extension before bind.
    override fun select(key: Int) { live?.select(key) }
    override fun remove(key: Int) = live?.remove(key) ?: false
    override fun move(key: Int, position: Int) = live?.move(key, position) ?: false
    override fun matches(key: Int, url: String) = live?.matches(key, url) ?: false
    override fun matchesCurrentSite(key: Int, url: String, privateMode: Boolean) =
        live?.matchesCurrentSite(key, url, privateMode) ?: false
    override fun goBack() = live?.goBack() ?: false
    override fun leaveExternal() = live?.leaveExternal() ?: false
    override fun restoreCount() = live?.restoreCount() ?: 0
    override fun restoreWindow() { live?.restoreWindow() }
    override fun clearWindow() = send { it.clearWindow() }
    override fun setRestoreEnabled(enabled: Boolean) {
        restoreEnabled = enabled
        live?.setRestoreEnabled(enabled)
    }
    override fun goForward() { live?.goForward() }
    override fun reloadOrStop() { live?.reloadOrStop() }
    override fun home() { live?.home() }
    override fun desktop(key: Int, address: String, enabled: Boolean) = live?.desktop(key, address, enabled) ?: false
    override fun transfer(id: String, command: DownloadCommand) = live?.transfer(id, command) ?: false
    override fun download(key: Int, url: String) = live?.download(key, url) ?: false
    override fun extensionInventory() = live?.extensionInventory().orEmpty()
    override fun changeExtension(id: String, version: String, command: String) =
        live?.changeExtension(id, version, command) ?: false
    override fun privateExtensions() = live?.privateExtensions().orEmpty()
    override fun setPrivateAccess(id: String, version: String, enable: Boolean) =
        live?.setPrivateAccess(id, version, enable) ?: false
    override fun matchesAction(key: Int, url: String) = live?.matchesAction(key, url) ?: false
    override fun actions() = live?.actions().orEmpty()
    override fun actionIcon(id: String) = live?.actionIcon(id)
    override fun invoke(id: String) = live?.invoke(id) ?: false
    override fun popup() = live?.popup()
    override fun closePopup() { live?.closePopup() }
    override fun recent() = live?.recent().orEmpty()
    override fun reopen(key: Long) = live?.reopen(key) ?: false
    override fun forget() = send { it.forget() }
    override fun suspendMedia(privateOnly: Boolean) { live?.suspendMedia(privateOnly) }
    override fun profile() = live?.profile()
    override fun pixels(width: Int, height: Int, depth: Int, done: Consumer<Bitmap?>) =
        live?.pixels(width, height, depth, done) ?: done.accept(null)
    override fun visual(done: Consumer<Boolean>) = live?.visual(done) ?: done.accept(false)
    override fun confirmDocumentScroll(done: Consumer<Boolean>) =
        live?.confirmDocumentScroll(done) ?: done.accept(false)
    override fun edges(done: Consumer<IntArray?>) = live?.edges(done) ?: done.accept(null)
    override fun find(text: String, forward: Boolean) = live?.find(text, forward) ?: false
    override fun finishFind() { live?.finishFind() }
    override fun defaultZoom() = live?.defaultZoom() ?: 0
    override fun setDefaultZoom(percent: Int): Boolean {
        if (live?.setDefaultZoom(percent) == true) return true
        // The native tab may bind after the initial system-font configuration.
        if (viewport == null || live?.defaultZoom()?.let { it > 0 } == true) return false
        launchZoom = percent
        return true
    }
    override fun zoomExceptions() = live?.zoomExceptions().orEmpty()
    override fun setHostZoom(host: String, percent: Int) = live?.setHostZoom(host, percent) == true
    override fun zoom() = live?.zoom() ?: 0
    override fun zoomTo(percent: Int) = live?.zoomTo(percent) ?: false
    override fun currentCertificate() = live?.currentCertificate()
    override fun addToDesktop(install: Boolean) = live?.addToDesktop(install) ?: false
    override fun printDocument() = live?.printDocument() ?: false
    override fun pin(key: Int, pinned: Boolean) = live?.pin(key, pinned) ?: false
    override fun evaluatePage(address: String, script: String, done: Consumer<String?>) =
        live?.evaluatePage(address, script, done) ?: done.accept(null)
    override fun surface() = live?.surface()
}
