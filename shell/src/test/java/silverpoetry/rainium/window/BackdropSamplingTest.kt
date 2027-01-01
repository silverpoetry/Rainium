package silverpoetry.rainium.window

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class BackdropSamplingTest {
    @Test fun abandonedCopyCannotBlockOrReplaceAResumedSurface() = runBlocking {
        val discarded = mutableListOf<Int>()
        lateinit var old: (Int?) -> Unit
        val sleeping = async(start = CoroutineStart.UNDISPATCHED) {
            awaitBackdropCopy<Int>({ discarded.add(it) }) { old = it }
        }
        sleeping.cancelAndJoin()
        lateinit var lost: (Int?) -> Unit
        assertNull(awaitBackdropCopy<Int>({ discarded.add(it) }, 30) { lost = it })
        val fresh = awaitBackdropCopy<Int>({ discarded.add(it) }) { it(3) }
        old(1)
        lost(2)
        assertEquals(3, fresh)
        assertEquals(listOf(1, 2), discarded)
    }

    @Test fun continuousPlaybackUsesVsyncAndOneCopyPerFrameBudget() = runBlocking {
        for (hz in listOf(30, 60, 90, 120)) {
            var tick = 0
            val samples = mutableListOf<Int>()
            val stop = object : RuntimeException() {}
            try {
                samplePlayback(still = false, read = { tick }, nextFrame = {
                    if (tick >= hz) throw stop
                    tick++ * 1_000_000_000L / hz
                }, present = { samples.add(it) })
            } catch (e: RuntimeException) {
                assertSame(stop, e)
            }
            assertEquals(30, samples.size)
            assertEquals(1, samples.first())
        }
    }

    @Test fun pausedSeekRecoversAfterMissesThenStopsSampling() = runBlocking {
        var calls = 0
        val frames = mutableListOf<Int>()
        withTimeout(2500) {
            samplePlayback(true, read = { (++calls).takeIf { it > 3 } }, nextFrame = { 0L }) {
                frames.add(it)
            }
        }
        assertEquals(listOf(4), frames)
    }
}
