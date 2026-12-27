package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class ToolbarScrollTest {
    private val scroll = ToolbarScroll()

    @Test fun smallMovementsDoNotHideAndReverseHasHysteresis() {
        scroll.begin(300f)
        scroll.move(205f)
        assertFalse(scroll.update(70f, true))
        assertTrue(scroll.update(95f, true))
        assertTrue(scroll.update(150f, true))
        scroll.move(226f)
        assertTrue(scroll.update(134f, true))
        assertFalse(scroll.update(129f, true))
        assertFalse(scroll.update(170f, true))
        scroll.move(176f)
        assertTrue(scroll.update(179f, true))
    }

    @Test fun programmaticScrollCannotHideAndTopAlwaysReveals() {
        assertFalse(scroll.update(900f, false))
        scroll.begin(80f)
        scroll.move(30f)
        assertFalse(scroll.update(935f, true))
        assertTrue(scroll.update(950f, true))
        assertTrue(scroll.update(Float.NaN, false))
        assertTrue(scroll.update(500f, false))
        scroll.end()
        assertFalse(scroll.update(-1f, false))
    }

    @Test fun viewportReflowAndFlingCannotReverseAnUpwardDrag() {
        scroll.begin(500f)
        scroll.move(380f)
        assertTrue(scroll.update(120f, true))
        repeat(6) {
            scroll.move(380f - it)
            assertTrue(scroll.update(60f, true))
            assertTrue(scroll.update(120f, true))
        }
        scroll.end()
        assertTrue(scroll.update(60f, true))
        scroll.begin(200f)
        scroll.move(250f)
        assertFalse(scroll.update(30f, true))
        assertFalse(scroll.update(120f, true))
    }

    @Test fun pinnedRootAndSeparateShortDragsDoNotAccumulate() {
        repeat(5) {
            assertFalse(scroll.update(0f, true))
            assertFalse(scroll.update(0f, false))
        }
        repeat(20) {
            assertFalse(scroll.update(25f * it, true))
            assertFalse(scroll.update(25f * it, false))
        }
    }
}
