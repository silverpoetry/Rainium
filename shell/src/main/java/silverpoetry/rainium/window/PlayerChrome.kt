package silverpoetry.rainium.window

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Stable
internal class PlayerChrome {
    var visible by mutableStateOf(true)
        private set
    var touched by mutableStateOf(false)
        private set
    private var revision by mutableIntStateOf(0)

    fun show() {
        visible = true
        revision++
    }

    fun hide() {
        visible = false
        revision++
    }

    fun toggle() {
        visible = !visible
        revision++
    }

    /** Observe all controls without consuming touches from the slider or video. */
    suspend fun observe(scope: PointerInputScope) = with(scope) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            touched = true
            try {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                } while (event.changes.any { it.pressed })
            } finally {
                touched = false
                revision++
            }
        }
    }

    @Composable
    fun AutoHide(playing: Boolean) {
        val accessibility = LocalAccessibilityManager.current
        val timeout = accessibility?.calculateRecommendedTimeoutMillis(
            3500L, containsIcons = true, containsText = true, containsControls = true) ?: 3500L
        LaunchedEffect(playing, visible, touched, revision, timeout) {
            if (!playing) visible = true
            else if (visible && !touched) {
                val before = revision
                delay(timeout)
                if (!touched && before == revision) visible = false
            }
        }
    }
}

internal fun playbackHint(feedback: String?, preview: SeekPreview?, boosted: Number?): String? {
    if (feedback != null) return feedback
    if (preview != null) {
        val sign = if (preview.delta < 0) "−" else "+"
        return sign + timestamp(kotlin.math.abs(preview.delta))
    }
    return boosted?.let { it.toString().removeSuffix(".0") + "×" }
}

@Composable
internal fun BoxScope.GestureHint(label: String, safe: PaddingValues) {
    Surface(Modifier.align(Alignment.TopCenter).padding(safe).padding(top = 12.dp),
        shape = CircleShape, color = Color.Black.copy(alpha = .64f), contentColor = Color.White) {
        Text(label, Modifier.padding(horizontal = 14.dp, vertical = 6.dp), maxLines = 1,
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
    }
}

/** Belongs to the decoder, including when playback moves into picture-in-picture. */
@Stable
internal class PauseTimer(val allowBackground: Boolean) {
    var deadline by mutableLongStateOf(0L)
        private set
    var preset by mutableIntStateOf(0)
        private set

    fun schedule(minutes: Int, now: Long) {
        require(minutes in presets)
        preset = minutes
        deadline = if (minutes == 0) 0L else now + minutes * 60_000L
    }

    fun fire(expected: Long, pause: () -> Unit) {
        if (deadline != expected || expected == 0L) return
        schedule(0, 0)
        pause()
    }

    companion object { val presets = listOf(0, 15, 30, 60) }
}

@Composable
internal fun rememberPauseTimer(player: silverpoetry.rainium.player.PlayerControls?, allowBackground: Boolean): PauseTimer {
    val timer = remember(player, allowBackground) { PauseTimer(allowBackground) }
    val deadline = timer.deadline
    if (deadline > 0L && player != null) LaunchedEffect(timer, deadline) {
        delay((deadline - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L))
        timer.fire(deadline) { player.setPlaying(false) }
    }
    return timer
}
