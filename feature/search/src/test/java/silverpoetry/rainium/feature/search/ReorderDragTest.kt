package silverpoetry.rainium.feature.search

import org.junit.Assert.*
import org.junit.Test

class ReorderDragTest {
    private val start = ReorderDrag(3, 25, 100, 350f, 300)

    @Test fun stationaryFingerMovesWithContentWhenScrolling() {
        val drag = start.move(240f)
        assertEquals(5, drag.target(300))
        assertEquals(15, drag.target(1300))
        assertEquals(-100f, drag.translation(15, 1300))
        assertEquals(0f, drag.translation(16, 1300))
        assertEquals(1240f, drag.translation(3, 1300))
        assertEquals(0.9f, drag.scrollFactor(0f..600f, 100f), 0.001f)
    }

    @Test fun reverseDirectionAndClampAtBothEnds() {
        val drag = start.move(700f).move(-1200f)
        assertEquals(0, drag.target(0))
        assertEquals(100f, drag.translation(1, 0))
        assertEquals(-1f, drag.scrollFactor(0f..600f, 100f))
        assertEquals(25, start.move(4000f).target(300))
        assertEquals(0f, start.scrollFactor(0f..600f, 100f))
    }
}
