package silverpoetry.rainium.player

import org.junit.Assert.*
import org.junit.Test

class SessionVolumeTest {
    @Test fun audioIsAvailableToBothProductBuildsButNotTestHarnesses() {
        assertTrue(SessionVolume.deviceAudio("silverpoetry.rainium"))
        assertTrue(SessionVolume.deviceAudio("silverpoetry.rainium.browser"))
        assertTrue(SessionVolume.deviceAudio("silverpoetry.rainium.source"))
        assertTrue(SessionVolume.deviceAudio("silverpoetry.rainium.review"))
        assertFalse(SessionVolume.deviceAudio("silverpoetry.rainium.review.test"))
        assertFalse(SessionVolume.deviceAudio("silverpoetry.rainium.chromium.lab"))
    }

    private class Stream(var step: Int = 6) : MediaStream {
        override var range = 1..11
        var writes = 0
        var deny = false
        override var index: Int
            get() = step
            set(value) {
                if (deny) throw SecurityException()
                writes++
                step = value
            }
    }

    @Test fun noWritesWhenOpeningOrMutingAndNoSecondGain() {
        val stream = Stream()
        val level = SessionVolume(stream)
        level.initialize(false)
        assertEquals(1f, level.gain)
        level.toggle()
        assertEquals(0f, level.gain)
        assertEquals(0, stream.writes)
        assertEquals(.5f, level.begin())
        assertEquals(.7f, level.change(.72f, false))
        assertEquals(8, stream.index)
        level.change(.73f, true)
        assertEquals(1, stream.writes)
        assertEquals(1f, level.gain)
        stream.step = 3
        assertEquals(.2f, level.begin())
        level.change(2f, true)
        assertEquals(11, stream.index)
    }

    @Test fun cancellationRestoresStepsButCannotUndoAKeyOrRouteChange() {
        val stream = Stream()
        val level = SessionVolume(stream)
        level.initialize(true)
        level.begin()
        level.change(.86f, false)
        level.change(null, false)
        assertEquals(6, stream.index)
        assertTrue(level.silent)
        level.begin()
        level.change(.4f, false)
        stream.step = 4
        level.change(null, false)
        assertEquals(4, stream.index)
        level.begin()
        stream.range = 0..15
        assertNull(level.change(.8f, true))
        assertEquals(4, stream.index)
    }

    @Test fun fixedOutputAndPermissionDenialLeaveTheStreamAlone() {
        val stream = Stream()
        val level = SessionVolume(stream)
        stream.deny = true
        level.begin()
        assertNull(level.change(.2f, true))
        stream.range = 0..0
        assertNull(level.begin())
        assertEquals(0, stream.writes)
    }
}
