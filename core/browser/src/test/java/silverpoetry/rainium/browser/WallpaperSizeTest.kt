package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class WallpaperSizeTest {
    @Test fun smallWindowsUseOnlyTheirCoverResolution() {
        assertEquals(WallpaperSize(1280, 960), WallpaperSize(1600, 1200).fit(WallpaperSize(100, 960)))
        assertEquals(WallpaperSize(17, 7), WallpaperSize(17, 7).fit(WallpaperSize(1080, 2220)))
        assertEquals(WallpaperSize(384, 640), WallpaperSize(360, 640).bucket())
        assertNotEquals(WallpaperSize(390, 844).bucket(), WallpaperSize(844, 390).bucket())
    }

    @Test fun capsBeforePixelAllocationAndAvoidsOverflow() {
        assertNull(WallpaperSize(Int.MAX_VALUE, Int.MAX_VALUE).fit())
        assertNull(WallpaperSize(32769, 1).fit())
        assertNull(WallpaperSize(12001, 10000).fit())
        for (size in listOf(WallpaperSize(32768, 1), WallpaperSize(2030, 12000), WallpaperSize(8000, 8000))) {
            val result = checkNotNull(size.fit())
            assertTrue(result.width <= 3072 && result.height <= 3072)
            assertTrue(result.width.toLong() * result.height <= 5_000_000L)
        }
    }
}
