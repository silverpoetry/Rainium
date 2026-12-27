package silverpoetry.rainium.window

import org.junit.Assert.*
import org.junit.Test

class LibraryIndicatorTest {
    @Test fun tapSelectsBeforeThePagerLands() {
        val indicator = LibraryIndicator()
        val tap = checkNotNull(indicator.request(false, true))
        assertTrue(indicator.selected(false))
        assertNull(indicator.request(false, true))
        indicator.finish(tap)
        assertTrue(indicator.selected(true))
    }

    @Test fun rapidReversalCanTargetTheStillCommittedPage() {
        val indicator = LibraryIndicator()
        val first = checkNotNull(indicator.request(false, true))
        val second = checkNotNull(indicator.request(false, false))
        indicator.finish(first)
        assertFalse(indicator.selected(true))
        val third = checkNotNull(indicator.request(false, true))
        indicator.finish(second)
        indicator.finish(first)
        assertTrue(indicator.selected(false))
        indicator.finish(third)
        assertTrue(indicator.selected(true))
    }

    @Test fun interruptionReleasesTheIndicatorToSwipeAndCancellation() {
        val indicator = LibraryIndicator()
        assertTrue(indicator.selected(true))
        val tap = checkNotNull(indicator.request(true, false))
        assertFalse(indicator.selected(true))
        indicator.finish(tap)
        assertTrue(indicator.selected(true))
        assertFalse(indicator.selected(false))
        assertNull(indicator.request(false, false))
    }
}
