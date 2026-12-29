package silverpoetry.rainium.chromium

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.BrowsingMode
import silverpoetry.rainium.browser.TabId
import silverpoetry.rainium.browser.TabInfo
import silverpoetry.rainium.browser.WindowState

class SourceHomeTransitionTest {
    private val tab = TabInfo(TabId(), BrowsingMode.REGULAR)
    private val home = WindowState(selected = tab, home = true)
    private val pending = home.copy(home = false, awaitingFirstFrame = true)
    private val transition = SourceHomeTransition()

    @Test fun provisionalAddressAndOldPaintCannotRevealThePage() {
        transition.started(1)
        assertTrue(transition.cover(1, home, tab, web = true, loading = true))
        assertNull(transition.request(1, loading = true, painted = true))
        transition.committed(1, error = false)
        assertTrue(transition.cover(1, pending, tab, web = true, loading = true))
        assertNull(transition.request(1, loading = true, painted = false))
        val first = checkNotNull(transition.request(1, loading = true, painted = true))
        assertNull(transition.request(1, loading = true, painted = true))
        assertTrue(transition.complete(first))
        assertFalse(transition.complete(first))
    }

    @Test fun redirectAndTabSwitchRejectOldVisualCallbacks() {
        transition.committed(1, error = false)
        val old = checkNotNull(transition.request(1, loading = true, painted = true))
        transition.committed(1, error = false)
        val final = checkNotNull(transition.request(1, loading = true, painted = true))
        assertFalse(transition.complete(old))
        val other = TabInfo(TabId(), BrowsingMode.PRIVATE)
        assertFalse(transition.cover(2, pending, other, web = true, loading = true))
        assertFalse(transition.complete(final))
    }

    @Test fun emptyDocumentsAndCancellationsDoNotNeedNonEmptyPaint() {
        transition.committed(1, error = false)
        assertTrue(transition.cover(1, home, tab, web = true, loading = false))
        assertNotNull(transition.request(1, loading = false, painted = false))
        transition.started(1)
        assertFalse(transition.cover(1, pending, tab, web = true, loading = false))
    }

    @Test fun aNewSurfaceWaitsForItsOwnFrameAndCannotReleaseAnOlderTab() {
        val other = TabInfo(TabId(), BrowsingMode.REGULAR)
        transition.committed(1, error = false)
        val old = checkNotNull(transition.request(1, loading = true, painted = true))
        assertTrue(transition.cover(2, pending, other, web = true, loading = true, newSurface = true))
        assertFalse(transition.complete(old))
        assertNull(transition.request(2, loading = true, painted = false))
        transition.committed(2, error = false)
        assertTrue(transition.cover(2, pending.copy(selected = other), other, web = true, loading = true))
        val current = checkNotNull(transition.request(2, loading = true, painted = true))
        assertTrue(transition.complete(current))
        assertFalse(transition.cover(3, pending, tab, web = false, loading = true, newSurface = true))
    }

    @Test fun neverCoverErrorPagesOrWebsiteToWebsiteNavigation() {
        transition.committed(1, error = true)
        assertFalse(transition.cover(1, pending, tab, web = true, loading = true))
        transition.committed(1, error = false)
        assertFalse(transition.cover(1, pending, tab, web = false, loading = true))
        assertFalse(transition.cover(1, home.copy(home = false), tab, web = true, loading = true))
    }
}
