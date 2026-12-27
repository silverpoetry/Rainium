package silverpoetry.rainium.window

import androidx.compose.runtime.mutableStateOf
import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.player.PlayerFrame

class PlaybackPresentationTest {
    @Test fun compactMuteChangesWithoutTrackingPlaybackTicks() {
        val frame = PlayerFrame(480, 270, 24000, 0, false, 1f, 1f, false, 1000, false, true)
        val frames = mutableStateOf<PlayerFrame?>(frame)
        val state = frames.presentation()
        assertTrue(checkNotNull(state.value).muted)
        frames.value = frame.copy(muted = false)
        val audible = checkNotNull(state.value)
        assertFalse(audible.muted)
        frames.value = frame.copy(muted = false, position = 500, buffered = 2500)
        assertSame(audible, state.value)
    }

    @Test fun progressMovesIndependentlyOfPlayerLayout() {
        val frames = mutableStateOf<PlayerFrame?>(null)
        val state = frames.presentation()
        assertNull(state.value)
        val frame = PlayerFrame(720, 1280, 9000, 1200, false, 1f, 1f, false, 3000, false, false)
        frames.value = frame
        val initial = checkNotNull(state.value)
        frames.value = frame.copy(position = 1300, buffered = 4500)
        assertSame(initial, state.value)
        assertEquals(1300, frames.value?.position)
        for (next in listOf(frame.copy(width = 1280), frame.copy(height = 720), frame.copy(paused = true),
            frame.copy(waiting = true), frame.copy(speed = 2f), frame.copy(volume = .8f),
            frame.copy(duration = 9200), frame.copy(boosted = true))) {
            frames.value = next
            assertNotEquals(initial, state.value)
        }
        frames.value = null
        assertNull(state.value)
    }
}
