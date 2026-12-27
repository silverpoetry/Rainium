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

    @Test fun speedSelectionEndsHoldAndCyclesWithoutDrift() {
        val rate = PlaybackRate()
        rate.select(2f)
        rate.boost(true, false)
        assertEquals(3f, rate.current)
        rate.cycle()
        assertFalse(rate.boosted)
        assertEquals(.75f, rate.current)
        rate.cycle()
        assertEquals(1f, rate.current)
        rate.select(3.5f)
        rate.boost(true, false)
        assertEquals(3.5f, rate.current)
        assertThrows(IllegalArgumentException::class.java) { rate.select(Float.NaN) }
    }
}
