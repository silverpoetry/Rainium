package silverpoetry.rainium.window

import androidx.compose.ui.graphics.Color
import org.junit.Assert.*
import org.junit.Test

class RenderLifecycleTest {
    private val foreground = RenderLifecycle(started = true)
    private val entering = PageMotion(initiallyVisible = false)
    private val entered = PageMotion(initiallyVisible = true)

    @Test fun opaquePageSuppressesOnlyOnceSettledAndRestoresBeforeExit() {
        val transition = foreground.behind(true, entering, Color.White)
        assertTrue(transition.active)
        assertFalse(transition.canSample)
        val covered = foreground.behind(true, entered, Color.White)
        assertTrue(covered.covered)
        assertFalse(covered.active)
        assertFalse(covered.canSample)
        assertSame(foreground, foreground.behind(false, entered, Color.White))
    }

    @Test fun translucentPagePickerAndOverviewCaptureKeepTheUnderlyingContent() {
        assertTrue(foreground.behind(true, entered, Color.White.copy(alpha = .8f)).active)
        assertTrue(foreground.behind(true, null, Color.White).active)
        assertTrue(foreground.behind(true, false, Color.White).active)
        assertTrue(foreground.behind(true, true, Color.White).covered)
    }

    @Test fun stoppingTheWindowSuspendsObserversWithoutBlankingSnapshots() {
        val background = RenderLifecycle(started = false)
        assertFalse(background.active)
        assertFalse(background.canSample)
        assertFalse(background.covered)
        assertTrue(foreground.canSample)
    }

    @Test fun aVisibleHomeKeepsItsOwnGlassThroughBothOverviewDirectionsWithoutWebReadback() {
        val moving = foreground.behind(true, false, Color.White)
        val resting = foreground.behind(true, true, Color.White)
        for (stage in listOf(foreground, moving, resting, moving, foreground)) {
            assertEquals(stage !== resting, stage.canDrawBackdrop(homeVisible = true))
            assertEquals(stage === foreground, stage.canDrawBackdrop(homeVisible = false))
        }
        val stopped = RenderLifecycle(started = false)
        assertFalse(stopped.canDrawBackdrop(homeVisible = true))
        assertFalse(stopped.canDrawBackdrop(homeVisible = false))
    }

    @Test fun closingAChildDoesNotExposeTheBrowserBehindItsParent() {
        val parent = foreground.behind(false, entered, Color.White)
        assertTrue(parent.active)
        assertTrue(parent.behind(true, entered, Color.Black).covered)
        val nested = foreground.behind(true, entered, Color.White)
        assertTrue(nested.behind(false, entering, Color.White).covered)
        assertTrue(nested.behind(true, entering, Color.Transparent).covered)
    }
}
