package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class WallpaperCropTest {
    private val start = WallpaperStyle(horizontal = 40, vertical = 60)

    @Test fun landscapeCanOnlyMoveHorizontally() {
        val crop = WallpaperCrop(400, 800, 1200, 600)
        assertEquals(1200, crop.overflowX)
        assertEquals(start.copy(horizontal = 50), crop.pan(start, -120f, 900f))
        assertEquals(0, crop.pan(start, 5000f, 0f).horizontal)
        assertEquals(100, crop.pan(start, -5000f, 0f).horizontal)
    }

    @Test fun portraitCanOnlyMoveVertically() {
        val crop = WallpaperCrop(800, 400, 600, 1200)
        assertEquals(start.copy(vertical = 50), crop.pan(start, 300f, 120f))
        assertEquals(start, WallpaperCrop(600, 1200, 300, 600).pan(start, 80f, -300f))
    }
}
