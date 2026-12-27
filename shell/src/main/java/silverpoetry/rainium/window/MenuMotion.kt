package silverpoetry.rainium.window

import androidx.compose.animation.core.animate
import silverpoetry.rainium.design.menuSpring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/** One owner of sheet position at a time. Only graphics layers read fraction while moving. */
internal class MenuMotion(private val scope: CoroutineScope, initial: Float = 0f) {
    var height = 0f
    var fraction by mutableFloatStateOf(initial)
        private set
    var fromHandle by mutableStateOf(false)
        private set
    private var settling: Job? = null

    fun dragTo(value: Float) {
        fromHandle = true
        settling?.cancel()
        settling = null
        fraction = value.coerceIn(0f, 1f)
    }

    fun settle(open: Boolean) {
        settling?.cancel()
        val target = if (open) 1f else 0f
        val start = fraction
        if (start == target) {
            fromHandle = false
            return
        }
        settling = scope.launch {
            animate(start, target, animationSpec = menuSpring(open)) { value, _ ->
                fraction = value.coerceIn(0f, 1f)
            }
            fraction = target
            fromHandle = false
        }
    }
}

/** Measure touches in the fixed parent. The translated handle is never the coordinate origin. */
internal fun Modifier.menuHandle(motion: MenuMotion, actions: BrowserActions, close: () -> Unit,
    gripOnly: Boolean = false) = pointerInput(motion, actions, close, gripOnly) {
    val grip = 40.dp.toPx()
    val threshold = 900.dp.toPx()
    val slop = viewConfiguration.touchSlop
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val h = motion.height
        val top = if (gripOnly) 0f else size.height - h * motion.fraction
        if (h <= 0f || (!motion.fromHandle && motion.fraction < .999f)) return@awaitEachGesture
        if (down.position.y < top) {
            down.consume()
            val up = waitForUpOrCancellation(PointerEventPass.Initial)
            if (up != null) {
                up.consume()
                if (actions.menuOpen) close()
            }
            return@awaitEachGesture
        }
        if (down.position.y > top + grip) return@awaitEachGesture
        val origin = motion.fraction
        motion.dragTo(origin)
        val tracker = VelocityTracker()
        tracker.addPosition(down.uptimeMillis, down.position)
        down.consume()
        var tracking = false
        var close = false
        try {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pointer = event.changes.singleOrNull()?.takeIf { it.id == down.id } ?: break
                if (pointer.isConsumed || motion.height != h) break
                val dy = pointer.position.y - down.position.y
                tracker.addPosition(pointer.uptimeMillis, pointer.position)
                pointer.consume()
                if (abs(dy) >= slop) tracking = true
                if (tracking) motion.dragTo(origin - dy / h)
                if (!pointer.pressed) {
                    if (tracking) {
                        val vy = tracker.calculateVelocity().y
                        close = vy > threshold || (vy > -threshold && (1f - motion.fraction) * h >
                            minOf(h * .36f, 104.dp.toPx()))
                    }
                    break
                }
            }
        } finally {
            if (actions.menuOpen) {
                if (close) actions.dismiss() else motion.settle(true)
            }
        }
    }
}
