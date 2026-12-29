package silverpoetry.rainium.window

import org.junit.Assert.*
import org.junit.Test

class NavigationSwipesTest {
    @Test fun dragFlickAndReversal() {
        assertFalse(SwipeTravel.accepts(4f, 1600f))
        assertFalse(SwipeTravel.accepts(33f, 40f))
        assertTrue(SwipeTravel.accepts(26f, 900f))
        assertTrue(SwipeTravel.accepts(56f, 0f))
        assertFalse(SwipeTravel.accepts(86f, -900f))
        assertFalse(SwipeTravel.accepts(-5f, 300f))
    }

    @Test fun aTopRowDoesNotRequireDraggingOutsideTheWindow() {
        val threshold = SwipeTravel.threshold(24f)
        assertFalse(SwipeTravel.accepts(9f, 0f, threshold))
        assertTrue(SwipeTravel.accepts(20f, 0f, threshold))
        assertTrue(SwipeTravel.progress(20f, SwipeTravel.travel(24f, 700f)) in 0.2f..0.5f)
        assertEquals(56f, SwipeTravel.threshold(720f), 0f)
        assertEquals(424f, SwipeTravel.travel(720f, 800f), .001f)
    }

    @Test fun resistanceIsContinuousAndReleaseInheritsSpeed() {
        val travel = 375f
        var last = 0f
        for (i in 1..900) {
            val p = SwipeTravel.progress(i.toFloat(), travel)
            assertTrue(p > last && p < .84f)
            assertEquals((p - last) * 100f, SwipeTravel.speed(i.toFloat(), travel, 100f), .001f)
            last = p
        }
        assertEquals(0f, SwipeTravel.progress(-4f, travel), 0f)
        assertTrue(SwipeTravel.speed(92f, travel, -500f) < 0f)
    }
}
