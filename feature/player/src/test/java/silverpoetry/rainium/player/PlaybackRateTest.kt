package silverpoetry.rainium.player

import org.junit.Assert.*
import org.junit.Test

class PlaybackRateTest {
    @Test fun releaseRestoresTheSiteRateAndPauseDoesNotStartPlayback() {
        val rate = PlaybackRate()
        rate.select(1.5f)
        rate.boost(true, false)
        assertEquals(2f, rate.current)
        rate.boost(false, false)
        assertEquals(1.5f, rate.current)
        rate.boost(true, true)
        assertFalse(rate.boosted)
        assertEquals(1.5f, rate.current)
    }

    @Test fun customHoldNeverSlowsPlaybackOrOverwritesANewChoice() {
        val rate = PlaybackRate()
        rate.select(2f)
        rate.boost(true, false, 1.5f)
        assertFalse(rate.boosted)
        rate.boost(true, false, 3f)
        assertEquals(3f, rate.current)
        rate.select(2.5f)
        rate.boost(false, false)
        assertFalse(rate.boosted)
        assertEquals(2.5f, rate.current)
        rate.select(3.5f)
        rate.boost(true, false)
        assertEquals(3.5f, rate.current)
        assertThrows(IllegalArgumentException::class.java) { rate.select(Float.NaN) }
    }
}
