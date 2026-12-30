package silverpoetry.rainium.window

import android.view.MotionEvent
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** One continuous position per document. Writes during a swipe are observed by
 * the toolbar layout, not the page composition. Only release needs a coroutine. */
@Stable
internal class DockMotion(
    private val scope: CoroutineScope,
    confirmScroll: (((Boolean) -> Unit) -> Unit)?,
) {
    private val travel = confirmScroll?.let { RootScrollTravel(it, ::advance) }

    fun onRootOffset(y: Float, user: Boolean) {
        travel?.offset(y, user)
    }

    private fun advance(delta: Float) {
        if (delta == 0f || delta < 0f && position.floatValue == 0f && !dragging && !restingCompact) return
        if (!dragging) {
            settleJob?.cancel()
            dragging = true
        }
        position.floatValue = DockScrollGesture.advance(position.floatValue, delta)
    }

    private val gesture = DockScrollGesture()
    private val velocity = VelocityTracker()
    private val position = mutableFloatStateOf(0f)
    val progress: State<Float> get() = position
    val compact by derivedStateOf { position.floatValue >= COMPACT }
    companion object { const val COMPACT = .72f }
    private var restingCompact by mutableStateOf(false)
    private var dragging = false
    private var settleJob: Job? = null

    fun onTouch(event: MotionEvent, density: Float) {
        val x = event.rawX / density
        val y = event.rawY / density
        when (val action = event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (dragging) finish(restingCompact)
                travel?.begin()
                gesture.begin(x, y)
                velocity.resetTracking()
                velocity.addPosition(event.eventTime, Offset(x, y))
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                velocity.addPosition(event.eventTime, Offset(x, y))
                gesture.move(x, y)?.let { delta ->
                    advance(travel?.consume(delta) ?: delta)
                }
                if (action == MotionEvent.ACTION_UP) {
                    travel?.end()
                    gesture.cancel()
                    if (dragging) {
                        val speed = -velocity.calculateVelocity().y
                        finish(DockScrollGesture.settle(position.floatValue, speed), speed)
                    }
                }
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> cancel()
        }
    }

    fun cancel() {
        travel?.end()
        gesture.cancel()
        if (dragging) finish(restingCompact)
    }

    fun expand() {
        travel?.end()
        gesture.cancel()
        finish(false)
    }

    fun dispose() {
        travel?.end()
        gesture.cancel()
        dragging = false
        settleJob?.cancel()
    }

    private fun finish(collapsed: Boolean, speed: Float = 0f) {
        dragging = false
        restingCompact = collapsed
        settleJob?.cancel()
        val end = if (collapsed) 1f else 0f
        val start = position.floatValue
        if (start == end) return
        val initial = DockScrollGesture.advance(start, speed * .08f)
        // Do not play backwards for a slow drag which stops short of halfway.
        val rate = if ((initial - start) * (end - start) > 0f) (initial - start) / .08f else 0f
        settleJob = scope.launch {
            animate(start, end, initialVelocity = rate, animationSpec = spring(1f, 520f, .001f)) { value, _ ->
                position.floatValue = value.coerceIn(0f, 1f)
            }
        }
    }
}

/** Android cancellation is delivered separately from the pointer stream. Observing
 * only raw MotionEvents leaves a partially dragged URL stranded on ACTION_CANCEL. */
internal data class ObserveDock(val motion: DockMotion) : ModifierNodeElement<DockObserver>() {
    override fun androidx.compose.ui.platform.InspectorInfo.inspectableProperties() { name = "observeDock" }
    override fun create() = DockObserver(motion)
    override fun update(node: DockObserver) {
        if (node.motion !== motion) {
            node.motion.cancel()
            node.motion = motion
        }
    }
}

internal class DockObserver(var motion: DockMotion) : Modifier.Node(), PointerInputModifierNode {
    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        if (pass != PointerEventPass.Initial) return
        val event = pointerEvent.motionEvent ?: return
        motion.onTouch(event, requireDensity().density)
    }

    override fun onCancelPointerInput() = motion.cancel()
}
