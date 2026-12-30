package silverpoetry.rainium.window

import org.junit.Assert.*
import org.junit.Test

class DockScrollGestureTest {
    @Test fun motionNeedsActualRootScrollAndIgnoresRestoredAndLateOffsets() {
        val travel = RootScrollTravel()
        travel.offset(88f, false)
        travel.begin()
        assertEquals(0f, travel.consume(36f), 0f)
        assertEquals(0f, travel.offset(88f, true), 0f)
        assertEquals(0f, travel.offset(95f, false), 0f)
        travel.end()
        assertEquals(0f, travel.offset(104f, true), 0f)
        travel.begin()
        assertEquals(0f, travel.consume(28f), 0f)
        assertEquals(28f, travel.offset(123f, true), 0f)
        assertEquals(0f, travel.offset(131f, true), 0f)
        assertEquals(5f, travel.consume(5f), 0f)
        assertEquals(-10f, travel.consume(-10f), 0f)
        travel.end()
        travel.begin()
        assertEquals(0f, travel.consume(8f), 0f)
        assertEquals(-4f, travel.consume(-4f), 0f)
        assertEquals(0f, travel.offset(150f, true), 0f)
    }

    @Test fun reservedFooterHoldsOnlyTheBottomDockAndReleasesItWithThePage() {
        val pending = PageEdge(null, null, pendingLayout = true)
        val fixed = PageEdge(null, null, fixedBottom = true)
        val empty = PageEdge(null, null)
        assertTrue(ToolbarBackdrop.CONTENT.holdsDockOpen(true, pending))
        assertTrue(ToolbarBackdrop.FOOTER.holdsDockOpen(true, fixed))
        assertTrue(ToolbarBackdrop.FOOTER.holdsDockOpen(true, null))
        assertFalse(ToolbarBackdrop.CONTENT.holdsDockOpen(true, empty))
        assertFalse(ToolbarBackdrop.CONTENT.holdsDockOpen(true, null))
        for (background in ToolbarBackdrop.entries) {
            assertFalse(background.holdsDockOpen(false, pending))
            assertFalse(background.holdsDockOpen(false, fixed))
        }
    }

    @Test fun followsFingerThroughHoldReversalAndBothStops() {
        val drag = DockScrollGesture()
        drag.begin(50f, 200f)
        var progress = 0f
        fun move(y: Int) {
            progress = DockScrollGesture.advance(progress, checkNotNull(drag.move(50f, y.toFloat())))
        }
        assertNull(drag.move(50f, 192f))
        move(173)
        assertEquals(.25f, progress, .001f)
        move(154)
        assertEquals(.5f, progress, .001f)
        move(154)
        assertEquals(.5f, progress, .001f)
        move(173)
        assertEquals(.25f, progress, .001f)
        move(33)
        assertEquals(1f, progress, .001f)
        move(52)
        assertEquals(.75f, progress, .001f)
        move(210)
        assertEquals(0f, progress, .001f)
        move(191)
        assertEquals(.25f, progress, .001f)
    }

    @Test fun releaseFollowsVelocityOrNearestEndWithoutJumpingAtStops() {
        assertTrue(DockScrollGesture.settle(.6f, -11f))
        assertFalse(DockScrollGesture.settle(.48f, 20f))
        assertTrue(DockScrollGesture.settle(.2f, 660f))
        assertFalse(DockScrollGesture.settle(.8f, -560f))
        assertFalse(DockScrollGesture.settle(0f, 990f))
        assertTrue(DockScrollGesture.settle(1f, -990f))
    }

    @Test fun carouselsAndCancelledPinchesNeverChangeDock() {
        val drag = DockScrollGesture()
        drag.begin(50f, 200f)
        assertNull(drag.move(80f, 190f))
        assertNull(drag.move(80f, 80f))
        drag.begin(50f, 200f)
        drag.cancel()
        assertNull(drag.move(50f, 80f))
        drag.begin(50f, 200f)
        assertEquals(112f, drag.move(55f, 80f)!!, .001f)
    }
}
