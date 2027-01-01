package silverpoetry.rainium.platform

import android.graphics.Bitmap
import android.view.SurfaceView
import android.view.View
import silverpoetry.rainium.browser.BrowserWindow
import silverpoetry.rainium.browser.ExtensionPanel
import silverpoetry.rainium.browser.PrivateExtension
import silverpoetry.rainium.browser.ExtensionShortcut
import silverpoetry.rainium.browser.ViewportEdges

/** Activity-scoped presentation. Never store these objects in window snapshots or repositories. */
interface BrowserViewport : BrowserWindow {
    override fun documentPlayer(video: silverpoetry.rainium.browser.PageVideo): VideoPresentation?
    val view: View
    var icons: SiteIcons?
    /** Protected layout vs. physical paint bounds in window pixels, applied atomically. */
    fun setViewportInsets(top: Int, bottom: Int, dock: Int)
    fun previewSurface(): SurfaceView?
    /** The caller owns a returned bitmap. False selects the SurfaceView fallback. */
    fun requestTabPreview(width: Int, height: Int, result: (Bitmap?) -> Unit): Boolean = false
    /** Positive depth reads the bottom, negative depth the top. Zero requests the entire surface. */
    fun requestPageBand(width: Int, height: Int, bottomPixels: Int, result: (Bitmap?) -> Unit): Boolean = false
    /** Compositor motion may continue without a root offset change inside a nested scroller. */
    fun isPageFlinging(): Boolean = false
    /** Only the visible document. Discard sampled pixels immediately, including in private mode. */
    fun pageEdgeSurface(): SurfaceView?
    /** At most one asynchronous response for the current document. */
    fun readViewportEdges(notify: (ViewportEdges?) -> Unit)
    /** Foreground paint, color and scroll-end notifications. Unsubscribe on cover or disposal. */
    fun observeEdgeFrames(listener: () -> Unit): AutoCloseable?
    /** Only the foreground, committed store listing may initiate installation. */
    fun storeState(id: String): Int
    fun installStoreFile(id: String, path: String, done: (String) -> Unit): Boolean
    fun extensionInventory(): silverpoetry.rainium.browser.ExtensionInventory? = null
    fun allowPrivateExtensions(allow: Boolean): Boolean = false
    fun changeExtension(item: PrivateExtension, action: silverpoetry.rainium.browser.ExtensionChange): Boolean = false
    fun privateExtensions(): List<PrivateExtension>
    fun setPrivateAccess(item: PrivateExtension, enable: Boolean): Boolean
    fun extensionView(panel: ExtensionPanel): View?
    fun extensionIcon(shortcut: ExtensionShortcut): Bitmap?
}

/** A separate decoder output, never the tab view or a copy of the page. */
interface VideoPresentation : silverpoetry.rainium.browser.DocumentPlayer {
    val output: View
    /** Small, transient sample of the dedicated video compositor, excluding browser UI. */
    fun readBackdrop(done: (Bitmap?) -> Unit)
}
