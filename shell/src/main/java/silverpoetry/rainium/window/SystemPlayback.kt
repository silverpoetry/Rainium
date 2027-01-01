package silverpoetry.rainium.window

import android.os.SystemClock
import androidx.compose.runtime.*
import silverpoetry.rainium.platform.MediaPlaybackState
import silverpoetry.rainium.platform.MediaTransport
import silverpoetry.rainium.player.PlayerControls
import silverpoetry.rainium.player.PlayerFrame

/** A late disposal from the previous decoder cannot remove the next one's state. */
internal class WindowMedia(private val change: (MediaPlaybackState?) -> Unit) {
    private var owner: MediaTransport? = null

    fun publish(next: MediaPlaybackState) {
        owner = next.controls
        change(next)
    }

    fun detach(closing: MediaTransport) {
        if (owner !== closing) return
        owner = null
        change(null)
    }
}

/** Chromium owns the Android session and its notification. The native decoder
 * supplies transport commands, clock discontinuities and metadata only. */
@Composable
internal fun SystemPlayback(player: PlayerControls, frames: State<PlayerFrame?>, card: MediaCard, bind: WindowMedia) {
    val info by rememberUpdatedState(card)
    LaunchedEffect(player, frames, bind) {
        val commands = object : MediaTransport {
            override fun playing(value: Boolean) = player.setPlaying(value)
            override fun stop() = player.close()
            override fun seek(positionMs: Long) {
                val duration = frames.value?.duration ?: return
                if (duration > 0) player.seek(positionMs.coerceIn(0L, duration.toLong() - 1).toInt())
            }
            override fun skip(deltaMs: Int) { frames.value?.let { seek(it.position.toLong() + deltaMs) } }
        }
        try {
            var clock = 0L
            var last: MediaPlaybackState? = null
            snapshotFlow { frames.value?.let { it to info } }.collect { event ->
                val (frame, metadata) = event ?: return@collect
                val rate = if (frame.paused || frame.waiting) 0f else frame.speed
                val now = SystemClock.elapsedRealtime()
                val previous = last
                if (previous != null && previous.paused == frame.paused && previous.speed == rate &&
                    previous.duration == frame.duration && previous.title == metadata.title &&
                    previous.site == metadata.site && previous.cover === metadata.cover &&
                    kotlin.math.abs(previous.position + (now - clock) * rate - frame.position) < 500f) return@collect
                val state = MediaPlaybackState(commands, metadata.title, metadata.site, metadata.cover,
                    frame.position, frame.duration, rate, frame.paused)
                clock = now
                last = state
                bind.publish(state)
            }
        } finally {
            bind.detach(commands)
        }
    }
}
