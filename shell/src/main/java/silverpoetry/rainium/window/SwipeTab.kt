package silverpoetry.rainium.window

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/** Stable hit area: translate only the contents. A vertical grid drag keeps its pointer.
 * Cancellation, another finger, a selection gesture or a disposed item never closes a tab. */
@Composable
internal fun SwipeTab(
    modifier: Modifier, enabled: Boolean, close: () -> Unit, content: @Composable () -> Unit
) {
    val dismiss by rememberUpdatedState(close)
    val feedback = LocalHapticFeedback.current
    val shift = remember { mutableFloatStateOf(0f) }
    val colors = MaterialTheme.colorScheme
    val drag = if (!enabled) Modifier else Modifier.pointerInput(feedback) {
        try {
            coroutineScope {
                var settling = false
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (settling) {
                        do {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                        return@awaitEachGesture
                    }
                    val width = size.width.toFloat()
                    val slop = viewConfiguration.touchSlop
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    var dragging = false
                    var released = false
                    var signaled = false
                    while (true) {
                        val change = awaitPointerEvent().changes.singleOrNull() ?: break
                        if (change.id != down.id || change.isConsumed) break
                        tracker.addPosition(change.uptimeMillis, change.position)
                        if (!change.pressed) {
                            released = change.changedToUp()
                            if (dragging) change.consume()
                            break
                        }
                        val delta = change.position - down.position
                        if (!dragging) {
                            if (delta.getDistance() <= slop) continue
                            if (!TabDismissPolicy.horizontal(delta.x, delta.y, slop)) break
                            dragging = true
                        }
                        change.consume()
                        val dx = (abs(delta.x) - slop).coerceIn(0f, width) * sign(delta.x)
                        shift.floatValue = dx
                        if (!signaled && abs(dx) >= TabDismissPolicy.threshold(width, density)) {
                            feedback.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                            signaled = true
                        }
                    }
                    if (!dragging) return@awaitEachGesture
                    val v = tracker.calculateVelocity()
                    val from = shift.floatValue
                    val commit = released && TabDismissPolicy.commit(from, v.x, v.y, width, density)
                    settling = true
                    launch {
                        try {
                            val end = if (commit) sign(from) * width else 0f
                            val spec = if (commit) tween<Float>(145, easing = FastOutLinearInEasing)
                                else tween(195, easing = BrowserMotion.easing)
                            animate(from, end, animationSpec = spec) { value, _ -> shift.floatValue = value }
                            if (commit) {
                                dismiss()
                                // Give a deferred browser publication its frame. If the
                                // item survives, restore it instead of leaving a hole.
                                repeat(2) { withFrameNanos { } }
                            }
                        } finally {
                            shift.floatValue = 0f
                            settling = false
                        }
                    }
                }
            }
        } finally {
            shift.floatValue = 0f
        }
    }
    // Only invalidate sibling order at the start/end of a swipe. The grid owns clipping.
    val raised by remember { derivedStateOf { shift.floatValue != 0f } }
    Box(modifier.fillMaxWidth().zIndex(if (raised) 1f else 0f).then(drag).drawBehind {
        val x = shift.floatValue
        if (x == 0f) return@drawBehind
        val threshold = TabDismissPolicy.threshold(size.width, density)
        val fraction = (abs(x) / threshold).coerceIn(0f, 1f)
        val padding = minOf(abs(x) * .5f, 32.dp.toPx())
        val center = Offset(if (x > 0) padding else size.width - padding, size.height * .5f)
        val radius = 19.dp.toPx() * fraction
        val fill = if (fraction < 1f) colors.surfaceVariant else colors.errorContainer
        val ink = if (fraction < 1f) colors.onSurfaceVariant else colors.onErrorContainer
        drawCircle(fill, radius, center, alpha = fraction)
        val arm = radius * .28f
        for (direction in -1..1 step 2) {
            val diagonal = Offset(arm, direction * arm)
            drawLine(ink, center - diagonal, center + diagonal, 2.dp.toPx(), StrokeCap.Round, alpha = fraction)
        }
    }) {
        Box(Modifier.fillMaxWidth().graphicsLayer {
            translationX = shift.floatValue
            val progress = (abs(translationX) / size.width.coerceAtLeast(1f)).coerceAtMost(1f)
            alpha = 1f - progress * progress
        }) { content() }
    }
}
