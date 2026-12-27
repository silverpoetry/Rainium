package silverpoetry.rainium.window

import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.structuralEqualityPolicy
import silverpoetry.rainium.player.PlayerFrame

/** The decoder viewport and controls depend on playback state. Only the timeline,
 * media session and seek gestures need position and buffered time on each tick. */
internal data class PlaybackPresentation(
    val width: Int, val height: Int, val duration: Int, val paused: Boolean,
    val volume: Float, val speed: Float, val boosted: Boolean, val waiting: Boolean, val muted: Boolean,
)

internal fun State<PlayerFrame?>.presentation() = derivedStateOf(structuralEqualityPolicy()) {
    value?.let {
        PlaybackPresentation(it.width, it.height, it.duration, it.paused, it.volume, it.speed, it.boosted, it.waiting, it.muted)
    }
}
