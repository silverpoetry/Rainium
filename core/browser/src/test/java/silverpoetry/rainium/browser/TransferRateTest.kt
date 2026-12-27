package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class TransferRateTest {
    @Test fun noRateUntilEnoughRealSamplesAndResumptionNeverUsesTotal() {
        val meter = TransferRates<String>()
        val prior = 9_800_000_000L
        assertNull(meter.observe("a", prior, 2000).bytesPerSecond)
        assertNull(meter.observe("a", prior+50_000, 2050).bytesPerSecond)
        val sample = meter.observe("a", prior+2_000_000, 3000)
        assertEquals(2_000_000L, sample.at(3000))
        assertEquals(99L, sample.remainingSeconds(prior+2_000_000, 10_000_000_000L, 3001))
        assertNull(sample.remainingSeconds(0, -1, 3000))
        assertEquals(0L, sample.at(7000))
        assertNull(sample.remainingSeconds(prior, 10_000_000_000L, 7200))
        meter.reset("a")
        assertNull(meter.observe("a", prior+3_000_000, 123000).bytesPerSecond)
    }

    @Test fun interleavingRollbackStallAndDeletion() {
        val meter = TransferRates<Int>()
        meter.observe(1, 1, 0)
        meter.observe(2, 0, 100)
        assertEquals(2000L, meter.observe(1, 1001, 500).bytesPerSecond)
        assertEquals(4000L, meter.observe(2, 4000, 1100).bytesPerSecond)
        assertEquals(0L, meter.observe(2, 4000, 2100).bytesPerSecond)
        assertNull(meter.observe(1, 0, 2000).bytesPerSecond)
        meter.retain(setOf(1))
        assertNull(meter.observe(2, 6000, 2400).bytesPerSecond)
        assertNull(meter.observe(1, 100, 1500).bytesPerSecond)
        assertNull(meter.observe(1, 10000, 10500).bytesPerSecond)
    }
}
