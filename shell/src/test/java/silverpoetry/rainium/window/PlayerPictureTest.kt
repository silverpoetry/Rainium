package silverpoetry.rainium.window

import org.junit.Assert.*
import org.junit.Test
import androidx.compose.ui.unit.IntRect

class PlayerPictureTest {
    @Test fun surfacesUseTheSameFrameWhileMenusAreOpenAndStopBehindPip() {
        for (panel in listOf(null, PlayerPanel.SPEED, PlayerPanel.QUICK)) {
            assertTrue(needsPlaybackBackdrop(true, false, true, panel))
            assertFalse(needsPlaybackBackdrop(false, false, true, panel))
            assertFalse(needsPlaybackBackdrop(true, true, true, panel))
            assertEquals(panel != null, needsPlaybackBackdrop(true, false, false, panel))
        }
        for (panel in listOf(PlayerPanel.EDIT, PlayerPanel.DETAILS)) {
            assertFalse(needsPlaybackBackdrop(true, false, true, panel))
        }
    }

    @Test fun sampleMatchesTheVisibleVideoAndNeverStretchesTheBlackBars() {
        val wide = Picture(1920, 1080, PictureMode.FIT)
        val (origin, size) = wide.backdropBounds(1000, 450)
        assertEquals(100, origin.x)
        assertEquals(0, origin.y)
        assertEquals(800, size.width)
        assertEquals(450, size.height)
        val (crop, drawn) = wide.copy(mode = PictureMode.CROP).backdropBounds(640, 450)
        assertEquals(-80, crop.x)
        assertEquals(800, drawn.width)
    }

    @Test fun draggingDownReachesTheBottomWithoutTuckingAndBothEdgesReopen() {
        val position = VideoPillPosition()
        position.move(-50f, -300f, 100f, 300f)
        position.move(0f, 350f, 100f, 300f)
        position.release(0f, 350f, 100f, 24f)
        assertEquals(1f, position.y)
        assertFalse(position.tucked)
        for (direction in listOf(-1f, 1f)) {
            position.move(130f * direction, 0f, 100f, 300f)
            position.release(130f * direction, 0f, 100f, 24f)
            assertTrue(position.tucked)
            assertEquals(if (direction > 0) 1f else 0f, position.x)
            position.move(-50f * direction, 0f, 300f, 300f)
            position.release(-50f * direction, 0f, 300f, 24f)
            assertFalse(position.tucked)
        }
        position.toggle()
        assertTrue(position.tucked)
        position.toggle()
        assertFalse(position.tucked)
    }

    @Test fun idleTuckIsOneShotAndIgnoresPlaybackRecomposition() {
        val pill = VideoPillPosition()
        val initial = requireNotNull(pill.idleRequest(300f, 24f))
        assertEquals(initial, pill.idleRequest(300f, 24f))
        pill.tuckIfIdle(initial, 300f, 24f)
        assertTrue(pill.tucked)
        assertNull(pill.idleRequest(300f, 24f))
        pill.toggle()
        pill.tuckIfIdle(initial, 300f, 24f)
        assertFalse(pill.tucked)
        val again = requireNotNull(pill.idleRequest(300f, 24f))
        pill.tuckIfIdle(again, 300f, 24f)
        assertTrue(pill.tucked)
    }

    @Test fun touchesCancelPendingTuckAndRestartOnLastRelease() {
        val pill = VideoPillPosition()
        val initial = requireNotNull(pill.idleRequest(100f, 24f))
        pill.touch(true)
        assertNull(pill.idleRequest(100f, 24f))
        pill.tuckIfIdle(initial, 100f, 24f)
        assertFalse(pill.tucked)
        pill.touch(false)
        pill.tuckIfIdle(initial, 100f, 24f)
        assertFalse(pill.tucked)
        assertNotEquals(initial, requireNotNull(pill.idleRequest(100f, 24f)))
    }

    @Test fun idleTuckPreservesHeightAndLeavesFloatingToolsAlone() {
        val pill = VideoPillPosition()
        val old = requireNotNull(pill.idleRequest(200f, 24f))
        pill.move(-100f, -100f, 200f, 400f)
        assertNull(pill.idleRequest(200f, 24f))
        pill.tuckIfIdle(old, 200f, 24f)
        assertFalse(pill.tucked)
        pill.move(-90f, 0f, 200f, 400f)
        val left = requireNotNull(pill.idleRequest(200f, 24f))
        pill.tuckIfIdle(left, 200f, 24f)
        assertTrue(pill.tucked)
        assertEquals(0f, pill.x)
        assertEquals(.75f, pill.y)
        pill.move(6f, -100f, 200f, 400f)
        pill.release(6f, -100f, 200f, 24f)
        assertTrue(pill.tucked)
        assertEquals(0f, pill.x)
        assertEquals(.5f, pill.y)
        pill.toggle()
        assertNotNull(pill.idleRequest(0f, 24f))
    }

    @Test fun aBrightCaptionOnDarkVideoDoesNotFlipTheWholeControl() {
        for (offset in 0..36) {
            val tone = controlTone { x, y ->
                assertTrue(x > 0f && x < 1f && y > 0f && y < 1f)
                if ((y * 180).toInt() in offset until offset + 48) 0xFFFFFF else 0x222222
            }
            assertTrue(useWhiteInk(tone, false))
            assertFalse(useWhiteInk(1f - tone, true))
        }
    }

    @Test fun pageInkPreservesPolarityAcrossSmallToneChanges() {
        assertTrue(useWhiteInk(.18f, false))
        assertTrue(useWhiteInk(.51f, true))
        assertFalse(useWhiteInk(.85f, true))
        assertFalse(useWhiteInk(.49f, false))
    }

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
