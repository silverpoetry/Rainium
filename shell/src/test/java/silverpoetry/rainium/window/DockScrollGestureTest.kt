package silverpoetry.rainium.window

import org.junit.Assert.*
import org.junit.Test

class DockScrollGestureTest {
    @Test fun motionNeedsActualRootScrollAndIgnoresRestoredAndLateOffsets() {
        val releases = mutableListOf<Float>()
        val travel = RootScrollTravel({ it(true) }, releases::add)
        travel.offset(88f, false)
        travel.begin()
        assertEquals(0f, travel.consume(36f), 0f)
        travel.offset(88f, true)
        travel.offset(95f, false)
        travel.end()
        travel.offset(104f, true)
        assertTrue(releases.isEmpty())
        travel.begin()
        assertEquals(0f, travel.consume(28f), 0f)
        travel.offset(123f, true)
        travel.offset(131f, true)
        assertEquals(listOf(28f), releases)
        assertEquals(5f, travel.consume(5f), 0f)
        assertEquals(-10f, travel.consume(-10f), 0f)
        travel.end()
        travel.begin()
        assertEquals(0f, travel.consume(8f), 0f)
        assertEquals(-4f, travel.consume(-4f), 0f)
        travel.offset(150f, true)
        assertEquals(listOf(28f), releases)
    }

    @Test fun promotedScrollerCannotMoveTheDockEvenOnItsFirstDrag() {
        val checks = mutableListOf<(Boolean) -> Unit>()
        val travel = RootScrollTravel(checks::add) { fail("promoted root must stay open") }
        travel.offset(0f, false)
        travel.begin()
        assertEquals(0f, travel.consume(26f), 0f)
        repeat(30) { travel.offset(it + 1f, true) }
        assertEquals(0f, travel.consume(48f), 0f)
        checks.single()(false)
        travel.offset(72f, true)
        assertEquals(0f, travel.consume(90f), 0f)
        assertEquals(-7f, travel.consume(-7f), 0f)
        assertEquals(1, checks.size)
    }

    @Test fun onlyThisDragCanConsumeItsBufferedTravelOnce() {
        val checks = mutableListOf<(Boolean) -> Unit>()
        val releases = mutableListOf<Float>()
        val travel = RootScrollTravel(checks::add, releases::add)
        travel.offset(0f, false)
        travel.begin()
        travel.offset(4f, true)
        travel.consume(14f)
        travel.end()
        travel.begin()
        travel.consume(10f)
        travel.offset(12f, true)
        checks.first()(true)
        assertEquals(0f, travel.consume(16f), 0f)
        assertTrue(releases.isEmpty())
        checks.last()(true)
        travel.offset(18f, true)
        assertEquals(listOf(26f), releases)
        assertEquals(6f, travel.consume(6f), 0f)
        travel.end()
        travel.begin()
        travel.offset(24f, true)
        travel.consume(17f)
        assertEquals(-4f, travel.consume(-4f), 0f)
        checks.last()(true)
        assertEquals(listOf(26f), releases)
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
