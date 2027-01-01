package silverpoetry.rainium.window

import org.junit.Assert.*
import org.junit.Test

class PlayerGesturesTest {
    @Test fun doubleTapRequiresTimingAndDistanceAndHandlesSlightMovement() {
        val first = PlayerTap(7100L, 160f, 260f)
        fun accepts(delay: Long, x: Float, y: Float) =
            first.followedBy(PlayerTap(7100L + delay, x, y), 40L, 300L, 48f)
        assertTrue(accepts(150, 178f, 271f))
        assertTrue(accepts(300, 160f, 260f))
        assertFalse(accepts(301, 160f, 260f))
        assertFalse(accepts(5, 160f, 260f))
        assertFalse(accepts(85, 200f, 300f))
    }

    @Test fun playheadAndBufferedLineUseOneCoordinateSystem() {
        for (rtl in listOf(false, true)) for (width in listOf(0f, 175.5f, 360f, 1575f)) {
            fun x(time: Float) = progressX(time, 2000, width, rtl)
            assertEquals(if (rtl) width else 0f, x(-1f), .001f)
            assertEquals(if (rtl) 0f else width, x(2100f), .001f)
            assertEquals(width * .5f, x(1000f), .001f)
            assertEquals(width * (if (rtl) .75f else .25f), x(500f), .001f)
            assertEquals(x(0f), x(Float.NaN), .001f)
        }
    }

    @Test fun verticalGesturesAreSideSpecificAndCannotBlackOutTheScreen() {
        assertEquals(Slide.SEEK, direction(48f, -12f, 12f, 100f))
        assertEquals(Slide.BRIGHTNESS, direction(3f, -30f, 18f, 100f))
        assertEquals(Slide.VOLUME, direction(3f, 30f, 82f, 100f))
        assertEquals(Slide.BRIGHTNESS, direction(3f, 30f, 21f, 100f))
        assertEquals(Slide.VOLUME, direction(3f, 30f, 79f, 100f))
        assertEquals(Slide.VOLUME, direction(3f, 30f, 50f, 100f))
        assertEquals(Slide.CANCEL, direction(30f, 2f, 5f, 100f, 12f, 12f))
        assertEquals(Slide.CANCEL, direction(3f, 30f, 5f, 100f, 12f, 12f))
        assertEquals(Slide.BRIGHTNESS, direction(3f, -30f, 25f, 100f, 12f, 12f))
        assertEquals(Slide.VOLUME, direction(3f, 30f, 85f, 100f, 12f, 12f))
        assertEquals(Slide.CANCEL, direction(3f, 30f, 95f, 100f, 12f, 12f))
        assertEquals(.05f, levelAt(.25f, .9f, true))
        assertEquals(0f, levelAt(.25f, .9f, false))
        assertEquals(1f, levelAt(.5f, -.75f, false))
    }

    @Test fun offsetAndBottomTimelineShowComplementaryInformation() {
        assertEquals("+0:13", playbackHint(null, SeekPreview(15_000, 28_000), null))
        assertEquals("−0:15", playbackHint(null, SeekPreview(15_000, 0), null))
        assertEquals(28_000f, timelinePosition(15_000, 30_000, null, SeekPreview(15_000, 28_000)))
        assertEquals(20_000f, timelinePosition(15_000, 20_000, null, SeekPreview(15_000, 28_000)))
        assertEquals(12_000f, timelinePosition(15_000, 30_000, 12_000f, null))
        assertEquals(15_000f, timelinePosition(15_000, 30_000, null, null))
        assertEquals("2×", playbackHint(null, null, 2f))
        assertEquals(null, playbackHint(null, null, null))
    }

    @Test fun shortClipsUseTheirDurationAndClampBothEnds() {
        assertEquals(20_000, previewSeek(10_000, 30_000, 1f / 3).target)
        assertEquals(0, previewSeek(1_000, 30_000, -1f).target)
        assertEquals(29_999, previewSeek(20_000, 30_000, 2f).target)
        assertEquals(0, previewSeek(8_000, 30_000, 0f).delta)
    }

    @Test fun longSwipesAreBoundedAndDoNotOverflow() {
        assertEquals(0, previewSeek(90_000, 900_000, -.5f).target)
        val middle = 3_600_000
        val movie = middle * 2
        fun move(x: Float) = previewSeek(middle, movie, x).delta
        assertEquals(6_000, move(.05f))
        assertEquals(12_000, move(.10f))
        assertEquals(946_500, move(.5f))
        assertEquals(-move(.5f), move(-.5f))
        assertEquals(movie - 1, previewSeek(0, movie, .90f).target)
        assertEquals(0, previewSeek(movie - 1, movie, -.90f).target)
        var previous = -middle
        for (i in -1000..1000) {
            val value = move(i / 1000f)
            assertTrue(value >= previous)
            previous = value
        }
        assertEquals(Int.MAX_VALUE - 1, previewSeek(Int.MAX_VALUE - 100, Int.MAX_VALUE, 1f).target)
        assertThrows(IllegalArgumentException::class.java) { previewSeek(0, 0, .1f) }
    }
}
