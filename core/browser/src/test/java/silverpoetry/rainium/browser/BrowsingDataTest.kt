package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class BrowsingDataTest {
    @Test fun rollingDurationAndAllTime() {
        val now = 1_800_000_000_000L
        assertEquals(0, DataPeriod.ALL.since(now))
        assertEquals(now - 900_000, DataPeriod.MINUTES_15.since(now))
        assertEquals(now - 3_600_000, DataPeriod.HOUR.since(now))
        assertEquals(now - 86_400_000, DataPeriod.DAY.since(now))
        assertEquals(now - 604_800_000, DataPeriod.WEEK.since(now))
        assertEquals(now - 2_419_200_000L, DataPeriod.FOUR_WEEKS.since(now))
        assertEquals(0, DataPeriod.WEEK.since(100))
        assertTrue(runCatching { DataPeriod.DAY.since(-1) }.isFailure)
    }

    @Test fun noUnknownHostOrNegativeEstimates() {
        assertTrue(runCatching { StoredSite(" ", 0, 0) }.isFailure)
        assertTrue(runCatching { StoredSite("test", 0, -1) }.isFailure)
        assertTrue(runCatching { StoredSite("test", -1, 1) }.isFailure)
    }
}
