package silverpoetry.rainium.window

import org.junit.Assert.*
import org.junit.Test

class TabStripMeasureTest {
    @Test fun tabsAreCompactWithARightHandActionAndNoRoundingOverflow() {
        assertEquals(TabStripMeasure(164, 164), TabStripMeasure.fit(970, 1, 124, 164))
        assertEquals(TabStripMeasure(161, 966), TabStripMeasure.fit(970, 6, 124, 164))
        assertEquals(TabStripMeasure(138, 966), TabStripMeasure.fit(970, 12, 124, 164))
        for (width in listOf(576, 720, 970, 1654, 2883, 5000)) for (count in 0..96) {
            val result = TabStripMeasure.fit(width, count, 124, 164)
            assertTrue(result.tab in 124..164)
            assertTrue(result.run <= width)
            assertEquals(minOf(count, width / 124) * result.tab, result.run)
            assertEquals(0, result.run % result.tab)
        }
    }
}
