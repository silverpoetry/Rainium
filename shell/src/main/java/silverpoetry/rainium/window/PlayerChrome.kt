package silverpoetry.rainium.window

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.padding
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

@Composable
internal fun GestureHint(label: String) {
    Surface(Modifier.padding(top = 16.dp), shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = .94f)) {
        Text(label, Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
            style = MaterialTheme.typography.titleSmall)
    }
}
