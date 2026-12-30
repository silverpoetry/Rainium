package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class ViewportEdgesTest {
    private val page = 0xffe6e6e6.toInt()
    private val blue = 0xff2266cc.toInt()
    private val red = 0xffbb3355.toInt()

    @Test fun promotedScrollerKeepsIndependentColorFlags() {
        for (flags in 0..11) {
            val base = ViewportEdges.from(intArrayOf(page, blue, red, flags))!!
            assertEquals(base.copy(separateScroller = true),
                ViewportEdges.from(intArrayOf(page, blue, red, flags or 16)))
        }
    }

    @Test fun ordinaryContentCannotTintEitherEdge() {
        assertEquals(ViewportEdges(page, page, false), ViewportEdges.from(intArrayOf(page, blue, red, 0)))
    }

    @Test fun fixedEdgesAreIndependentAndReleaseWithTheElement() {
        assertEquals(ViewportEdges(blue, page, false), ViewportEdges.from(intArrayOf(page, blue, red, 1)))
        assertEquals(ViewportEdges(page, red, true), ViewportEdges.from(intArrayOf(page, blue, red, 2)))
        assertEquals(ViewportEdges(blue, red, true), ViewportEdges.from(intArrayOf(page, blue, red, 3)))
        assertEquals(ViewportEdges(page, page, true), ViewportEdges.from(intArrayOf(page, 0, 0, 2)))
    }

    @Test fun invalidatedMainFramesCannotIntroduceClearOrWhite() {
        assertNull(ViewportEdges.from(intArrayOf(page, blue, red, 12)))
        assertNull(ViewportEdges.from(intArrayOf(page, blue, red, 28)))
        assertNull(ViewportEdges.from(intArrayOf(page, blue, red, 32)))
        assertNull(ViewportEdges.from(null))
        assertNull(ViewportEdges.from(intArrayOf(page, blue)))
        assertNull(ViewportEdges.from(intArrayOf(0, blue, red, 2)))
        assertNull(ViewportEdges.from(intArrayOf(page, blue, red, -1)))
    }
}
