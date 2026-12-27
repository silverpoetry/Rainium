package silverpoetry.rainium.window

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class BrowserMotionTest {
    private class Clock(var limit: Int = Int.MAX_VALUE) : MonotonicFrameClock {
        var ticks = 0
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            if (ticks >= limit) throw CancellationException("route changed")
            return onFrame(++ticks * 10_000_000L)
        }
    }

    @Test fun durationAndContinuousFinalPixel() {
        val samples = (0..1000).map { BrowserMotion.easing.transform(it / 1000f) }
        assertEquals(0f, samples.first())
        assertEquals(1f, samples.last())
        assertTrue(samples.zipWithNext().all { (a, b) -> a <= b })
        // No endpoint discontinuity even on a wide tablet.
        assertTrue((1f - samples[999]) * 4096f < .5f)
        val clock = Clock()
        val motion = PageMotion(initiallyVisible = false)
        runBlocking(clock) { motion.moveTo(true) }
        assertTrue(motion.entered)
        assertEquals(BrowserMotion.duration, (clock.ticks - 1) * 10)
        runBlocking(clock) { motion.moveTo(false) }
        assertEquals(0f, motion.progress)
        assertFalse(motion.entered)
    }

    @Test fun restoringAnExistingPageCostsNoFrameAndReducedMotionFinishes() {
        val motion = PageMotion(initiallyVisible = true)
        val clock = Clock(2)
        runBlocking(clock) { motion.moveTo(true) }
        assertEquals(0, clock.ticks)
        val noMotion = object : MotionDurationScale { override val scaleFactor = 0f }
        runBlocking(clock + noMotion) { motion.moveTo(false) }
        assertEquals(0f, motion.progress)
        assertFalse(motion.entered)
        assertTrue(clock.ticks <= 2)
    }

    @Test fun reversingAnUnfinishedPageStartsAtItsActualPosition() {
        val motion = PageMotion(initiallyVisible = false)
        try {
            runBlocking(Clock(limit = 8)) { motion.moveTo(true) }
            fail("Motion finished before the interruption")
        } catch (_: CancellationException) { }
        val partial = motion.progress
        assertTrue(partial > 0f && partial < 1f)
        val clock = Clock()
        runBlocking(clock) { motion.moveTo(false) }
        assertEquals(0f, motion.progress)
        assertEquals(partial * BrowserMotion.duration, (clock.ticks - 1) * 10f, 10.1f)
    }
}
