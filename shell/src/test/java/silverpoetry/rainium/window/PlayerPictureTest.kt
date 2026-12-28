package silverpoetry.rainium.window

import org.junit.Assert.*
import org.junit.Test
import androidx.compose.ui.unit.IntRect

class PlayerPictureTest {
    @Test fun onlyAppOpDenialShouldSendPeopleToSystemSettings() {
        val settings = "请在系统设置中允许画中画"
        assertEquals(settings, pipFailure(android.app.AppOpsManager.MODE_IGNORED))
        assertEquals(settings, pipFailure(android.app.AppOpsManager.MODE_ERRORED))
        assertNotEquals(settings, pipFailure(android.app.AppOpsManager.MODE_ALLOWED))
        assertNotEquals(settings, pipFailure(android.app.AppOpsManager.MODE_DEFAULT))
        assertNotEquals(settings, pipFailure(null))
    }

    @Test fun windowHintExcludesBarsAndIncludesMiniPlayerPosition() {
        val wide = Picture(1920, 1080, PictureMode.FIT)
        val tall = Picture(1080, 1920, PictureMode.FIT)
        assertEquals(IntRect(0, 370, 390, 589), wide.sourceRect(IntRect(0, 0, 390, 958)))
        assertEquals(IntRect(200, 80, 504, 251), wide.sourceRect(IntRect(200, 80, 504, 251)))
        assertEquals(IntRect(175, 0, 625, 800), tall.sourceRect(IntRect(0, 0, 800, 800)))
        assertEquals(IntRect(120, 100, 440, 280), Picture(320,180,PictureMode.ORIGINAL)
            .sourceRect(IntRect(40, 40, 520, 340)))
        val host = IntRect(7, 9, 600, 251)
        assertEquals(host, tall.copy(mode = PictureMode.CROP).sourceRect(host))
        assertNull(wide.sourceRect(IntRect.Zero))
        assertNull(Picture(0, 0, PictureMode.FIT).sourceRect(host))
    }

    @Test fun originalDoesNotUpscaleOrOverflow() {
        val clip = Picture(240, 136, PictureMode.ORIGINAL)
        assertEquals(240 to 136, clip.viewport(840, 790))
        assertEquals(120 to 68, clip.viewport(120, 400))
        assertEquals(120 to 68, clip.viewport(200, 68))
    }

    @Test fun fitAndCropPreserveShapeInBothOrientations() {
        val wide = Picture(1920, 1080, PictureMode.FIT)
        val tall = Picture(1080, 1920, PictureMode.FIT)
        assertEquals(800 to 450, wide.viewport(800, 800))
        assertEquals(450 to 800, tall.viewport(800, 800))
        assertEquals(1f to 1f, wide.cropScale(800, 800))
        val crop = wide.copy(mode = PictureMode.CROP)
        assertEquals(800 to 800, crop.viewport(800, 800))
        assertEquals(16f / 9 to 1f, crop.cropScale(800, 800))
        assertEquals(1f to 16f / 9, tall.copy(mode = PictureMode.CROP).cropScale(800, 800))
        assertEquals(1f to 1f, crop.cropScale(0, 0))
        assertEquals(1f to 1f, crop.cropScale(160, 90))
    }
}
