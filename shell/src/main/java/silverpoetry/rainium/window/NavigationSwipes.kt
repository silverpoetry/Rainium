package silverpoetry.rainium.window

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import silverpoetry.rainium.browser.BrowserCommand
import silverpoetry.rainium.browser.BrowserCommand.*
import silverpoetry.rainium.browser.TabInfo
import kotlin.math.abs

/** Distances and release velocities use logical pixels and seconds. */
internal object SwipeTravel {
    // A tablet's top row may leave just 24 dp before the edge of the
    // window. Use the actual available distance, also in split screen.
    fun threshold(room: Float) = (room * .68f).coerceIn(16f, 56f)

    fun travel(room: Float, height: Float) =
        minOf((height * .53f).coerceIn(220f, 490f), (room * 1.36f).coerceAtLeast(42f))

    fun accepts(up: Float, velocity: Float, threshold: Float = 56f): Boolean =
        up >= minOf(18f, threshold) && velocity > -360f && (up >= threshold || velocity >= 640f)

    // Start near 1:1, then resist the last part of the pull. Never open
    // the whole grid while the user's finger still controls the current tab.
    fun progress(up: Float, travel: Float): Float {
        val x = up.coerceAtLeast(0f) / travel.coerceAtLeast(1f)
        return .84f * x / (.84f + x)
    }

    fun speed(up: Float, travel: Float, velocity: Float): Float {
        val scale = 1f - progress(up, travel) / .84f
        return (velocity * scale * scale / travel.coerceAtLeast(1f)).coerceIn(-4f, 4f)
    }
}

internal class OverviewPull(val tab: TabInfo, private val travel: Float) {
    var fraction by mutableFloatStateOf(0f)
        private set
    val release = CompletableDeferred<Boolean>()
    var velocity = 0f
        private set

    fun seek(up: Float) {
        if (!release.isCompleted) fraction = SwipeTravel.progress(up, travel)
    }

    fun finish(open: Boolean, up: Float = 0f, speed: Float = 0f) {
        if (release.isCompleted) return
        velocity = SwipeTravel.speed(up, travel, speed)
        release.complete(open)
    }
}

internal data class SwipeButton(
    val key: BrowserCommand, val action: BrowserCommand?, val horizontal: Boolean,
    val pointer: PointerId, val downTime: Long,
)

private const val LensDistance = 65f
internal fun lensTravel(distanceDp: Float) = kotlin.math.tanh(distanceDp / LensDistance)

// Match the slope of the resisted drag at release, including a change of direction.
internal fun lensVelocity(pull: Float, velocityDp: Float) =
    (velocityDp * (1f - pull * pull) / LensDistance).coerceIn(-8f, 8f)

internal class BarGestures {
    private var settling: Job? = null
    var refraction by mutableFloatStateOf(0f)
        private set

    fun refract(displacementDp: Float) {
        settling?.cancel()
        settling = null
        refraction = lensTravel(displacementDp)
    }

    fun relax(scope: CoroutineScope, velocityDp: Float) {
        if (refraction == 0f || settling != null) return
        settling = scope.launch {
            animate(refraction, 0f, initialVelocity = lensVelocity(refraction, velocityDp),
                animationSpec = spring(.76f, 460f, .001f)) { value, _ ->
                refraction = value
            }
            refraction = 0f
            settling = null
        }
    }

    var armed: SwipeButton? = null
    var hint by mutableStateOf<BrowserCommand?>(null)
    var hintProgress by mutableFloatStateOf(0f)
    var pull: OverviewPull? = null
    fun reset() {
        settling?.cancel()
        settling = null
        refraction = 0f
        pull?.finish(false)
        pull = null
        hint = null
        armed = null
    }
}

/** Children only identify the hit target. The stationary window tracks the
 * gesture even after the dock shrinks or a live home starts to move. */
internal fun Modifier.swipeTarget(
    gestures: BarGestures, key: BrowserCommand, action: BrowserCommand?, horizontal: Boolean,
): Modifier {
    if (action == null && !horizontal) return this
    return pointerInput(gestures, key, action, horizontal) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            gestures.armed = SwipeButton(key, action, horizontal, down.id, down.uptimeMillis)
        }
    }
}

@Composable
internal fun Modifier.navigationSwipes(actions: BrowserActions): Modifier {
    val haptic = LocalHapticFeedback.current
    val direction = LocalLayoutDirection.current
    val gestures = actions.gestures
    val scope = rememberCoroutineScope()
    val liquid = actions.options[Option.LIQUID_BAR] && actions.options[Option.DOCK_BLUR] &&
        silverpoetry.rainium.design.supportsGlass()
    DisposableEffect(gestures, liquid) { onDispose { gestures.reset() } }
    return pointerInput(actions, direction, haptic, liquid) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            val button = gestures.armed ?: return@awaitEachGesture
            gestures.armed = null
            if (button.pointer != down.id || down.uptimeMillis != button.downTime ||
                actions.panel != null || actions.menuOpen || actions.configuring) return@awaitEachGesture
            val tab = actions.context().state.selected ?: return@awaitEachGesture
            val tracker = VelocityTracker()
            tracker.addPosition(down.uptimeMillis, down.position)
            var vertical: Boolean? = null
            val slop = viewConfiguration.touchSlop
            val room = down.position.y / density
            val threshold = SwipeTravel.threshold(room)
            val command = button.action
            var pull: OverviewPull? = null
            var notified = false
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val point = event.changes.singleOrNull()?.takeIf { it.id == down.id } ?: break
                    if (point.isConsumed) break
                    val delta = point.position - down.position
                    tracker.addPosition(point.uptimeMillis, point.position)
                    val up = -delta.y / density
                    val sideways = abs(delta.x)
                    if (vertical == null) {
                        if (!point.pressed || point.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) break
                        if (delta.getDistance() <= slop) continue
                        vertical = when {
                            -delta.y > sideways * 1.18f && command != null -> true
                            sideways > abs(delta.y) * 1.18f && button.horizontal -> false
                            delta.getDistance() < slop * 2f -> continue
                            else -> break
                        }
                        if (actions.context().state.selected != tab || actions.panel != null || actions.menuOpen) break
                        if (vertical) {
                            if (command == null || !actions.context().enabled(command)) break
                            if (command == TABS) {
                                val travel = SwipeTravel.travel(room, size.height / density)
                                if (!actions.run(TABS)) break
                                pull = OverviewPull(tab, travel)
                                gestures.pull = pull
                            } else gestures.hint = command
                        }
                    }
                    point.consume()
                    if (vertical == true) {
                        pull?.seek(up)
                        if (pull == null) gestures.hintProgress = up / threshold
                        if (up >= threshold && !notified) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            notified = true
                        }
                    } else if (liquid) {
                        val passedSlop = (sideways - slop).coerceAtLeast(0f)
                        gestures.refract(kotlin.math.sign(delta.x) * passedSlop / density)
                    }
                    if (point.pressed) continue
                    if (actions.context().state.selected != tab) break
                    if (vertical == true) {
                        val speed = -tracker.calculateVelocity().y / density
                        val accept = SwipeTravel.accepts(up, speed, threshold) && -delta.y > sideways
                        if (pull != null) pull.finish(accept, up, speed)
                        else if (accept && command != null && actions.panel == null) actions.run(command)
                    } else if (sideways >= 36.dp.toPx() && sideways > abs(delta.y) && actions.panel == null) {
                        val next = (delta.x < 0f) == (direction == LayoutDirection.Ltr)
                        actions.run(if (next) NEXT_TAB else PREVIOUS_TAB)
                    }
                    break
                }
            } finally {
                pull?.finish(false)
                gestures.hint = null
                if (vertical == false && liquid) gestures.relax(scope, tracker.calculateVelocity().x / density)
            }
        }
    }
}

@Composable
internal fun BoxScope.SwipeHint(gestures: BarGestures, top: Boolean) {
    val action = gestures.hint ?: return
    val enabled by remember { derivedStateOf { gestures.hintProgress >= 1f } }
    Surface(
        modifier = Modifier.align(if (top) Alignment.TopCenter else Alignment.BottomCenter)
            .safeDrawingPadding().padding(vertical = 82.dp).graphicsLayer {
                val p = gestures.hintProgress.coerceIn(0f, 1f)
                alpha = p * .55f + .45f
                translationY = (1f - p) * 12.dp.toPx()
                scaleX = .92f + .08f * p
                scaleY = scaleX
            },
        shape = CircleShape,
        color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Text(if (enabled) "松开 · " + action.label else "上滑 · " + action.label,
            Modifier.padding(horizontal = 18.dp, vertical = 10.dp), style = MaterialTheme.typography.labelLarge)
    }
}
