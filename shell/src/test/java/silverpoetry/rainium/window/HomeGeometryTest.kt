package silverpoetry.rainium.window

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.*

class HomeGeometryTest {
    @Test fun delayedRestoreChangesOnlyTheTailAndRespectsReorderedBlocks() {
        val blocks = HomeBlock.entries
        val sizes = intArrayOf(90, 54, 242)
        val anchors = mapOf(HomeBlock.CLOCK to 200, HomeBlock.SITES to 657, HomeBlock.SEARCH to 423)
        val y = HomePlacement.positions(blocks, sizes, 640, 60, 30, anchors)
        val before = y.copyOf()
        assertEquals(640, homeScrollHeight(640, y, sizes, 0))
        assertEquals(maxOf(640, y[2] + sizes[2] + 100), homeScrollHeight(640, y, sizes, 100))
        assertArrayEquals(before, y)
        assertEquals(730, homeScrollHeight(640, intArrayOf(540, 80, 190), sizes, 100))
        assertEquals(640, homeScrollHeight(640, intArrayOf(), intArrayOf(), 100))
    }
}
