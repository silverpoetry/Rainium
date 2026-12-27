package silverpoetry.rainium.window

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperFilterTest {
    @Test fun skyRetainsColorEvenAtTheEdgeOfAnExtremelyNarrowWindow() {
        for ((w, h) in listOf(1 to 1, 1 to 166, 336 to 2, 336 to 336)) {
            val sky = IntArray(w * h) { 0x7f18a4fe }
            val softened = sky.copyOf()
            softenPixels(softened, w, h, 9)
            assertArrayEquals(sky, softened)
        }
    }

    @Test fun tinyWindowIsSymmetricAndChannelsStayIndependent() {
        val w = 19
        val h = 13
        val data = IntArray(w * h) { 0xff0000fc.toInt() }
        data[data.size / 2] = 0xff00fffc.toInt()
        softenPixels(data, w, h, 2)
        assertArrayEquals(data, data.reversedArray())
        assertTrue(data.all { (it and 0xffff00ff.toInt()) == 0xff0000fc.toInt() })
        assertTrue(data[w * 6 + 8] > data[w * 6])
        assertTrue(data[w * 5 + 9] == data[w * 6 + 8])
    }
}
