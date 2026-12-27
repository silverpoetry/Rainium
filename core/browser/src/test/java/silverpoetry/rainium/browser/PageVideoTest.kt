package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.VideoAction.*
import java.util.UUID

class PageVideoTest {
    private val video = PageVideo(UUID.randomUUID(), paused = false, speed = 1.0, seekable = false)

    @Test fun liveAndPausedControlsRespectCapabilities() {
        assertFalse(video.accepts(REWIND))
        assertFalse(video.accepts(FORWARD))
        assertTrue(video.accepts(PAUSE))
        assertFalse(video.accepts(PLAY))
        val paused = video.copy(paused = true, seekable = true)
        assertTrue(paused.accepts(REWIND))
        assertTrue(paused.accepts(PLAY))
        assertFalse(paused.accepts(PAUSE))
        assertTrue(paused.accepts(DISMISS))
    }

    @Test fun invalidSpeedDoesNotReachTheUi() {
        listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY).forEach {
            assertThrows(IllegalArgumentException::class.java) { video.copy(speed = it) }
        }
    }
}
