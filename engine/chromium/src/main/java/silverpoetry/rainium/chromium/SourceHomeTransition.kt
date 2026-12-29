package silverpoetry.rainium.chromium

import silverpoetry.rainium.browser.TabInfo
import silverpoetry.rainium.browser.WindowState

/** One foreground document. Never store a frame or URL here. Chromium can
 * publish the new address while the surface still contains a previous page. */
internal class SourceHomeTransition {
    private var committed: Int? = null
    private var failed: Int? = null
    private var pending: Any? = null

    fun started(key: Int) {
        if (committed == key) {
            committed = null
            pending = null
        }
        if (failed == key) failed = null
    }

    fun committed(key: Int, error: Boolean) {
        pending = null
        committed = key.takeUnless { error }
        failed = key.takeIf { error }
    }

    fun cover(key: Int, previous: WindowState, selected: TabInfo, web: Boolean, loading: Boolean,
              newSurface: Boolean = false): Boolean {
        val sameTab = previous.selected == selected
        // A newly selected tab has no outgoing document in its SurfaceView.
        // Transfer ownership only after cancelling the old tab's visual token.
        if (!sameTab) cancel()
        val starting = newSurface && !sameTab && loading
        val continuing = sameTab && (previous.home || previous.awaitingFirstFrame)
        val keep = web && failed != key && (starting || continuing) && (loading || committed == key)
        if (!keep) cancel()
        return keep
    }

    /** A blank document may finish without a non-empty paint. Both paths
     * still require the new document's compositor acknowledgement. */
    fun request(key: Int, loading: Boolean, painted: Boolean): Any? {
        if (committed != key || pending != null || loading && !painted) return null
        return Any().also { pending = it }
    }

    fun cancel() { pending = null }

    fun owns(token: Any) = pending === token

    fun complete(token: Any): Boolean {
        if (pending !== token) return false
        cancel()
        return true
    }
}
