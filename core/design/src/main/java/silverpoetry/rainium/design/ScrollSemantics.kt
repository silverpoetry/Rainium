package silverpoetry.rainium.design

import android.view.View
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.SemanticsModifierNode
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.node.requireView
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Place on the scroll owner, before Foundation's scroll modifier. Keep its exact position,
 * extents, direction, index mapping and actions. Only coalesce the snapshot invalidations
 * from intermediate touch positions. Changes to items, labels, focus and selection stay live.
 */
fun Modifier.scrollSemantics(state: ScrollableState): Modifier = then(ScrollEvents(state))

fun Modifier.browserVerticalScroll(state: ScrollState): Modifier =
    scrollSemantics(state).verticalScroll(state)

fun Modifier.browserHorizontalScroll(state: ScrollState): Modifier =
    scrollSemantics(state).horizontalScroll(state)

internal fun ScrollAxisRange.observingScroll(
    batching: () -> Boolean,
    tick: () -> Unit,
): ScrollAxisRange {
    val position = value
    return ScrollAxisRange(
        value = {
            if (batching()) {
                tick()
                Snapshot.withoutReadObservation(position)
            } else position()
        },
        maxValue = maxValue,
        reverseScrolling = reverseScrolling,
    )
}

private data class ScrollEvents(val state: ScrollableState) : ModifierNodeElement<ScrollEventsNode>() {
    override fun create() = ScrollEventsNode(state)
    override fun update(node: ScrollEventsNode) = node.bind(state)
    override fun InspectorInfo.inspectableProperties() { name = "scrollSemantics" }
}

// Compose batches recurring accessibility events at 100 ms. Sample within that interval.
// The first and last position are observed directly, even for short or cancelled gestures.
private const val SampleMillis = 80L

private class ScrollEventsNode(private var state: ScrollableState) :
    Modifier.Node(), SemanticsModifierNode, ObserverModifierNode, PointerInputModifierNode {
    private var touching = false
    private var view: View? = null
    private var manager: AccessibilityManager? = null
    private var job: Job? = null
    private val sample = mutableIntStateOf(0)

    // isInTouchMode can stay true long after a tap. Only a physical touch can start
    // batching. A keyboard, wheel or accessibility action keeps Foundation's own cadence.
    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        if (pass != PointerEventPass.Initial) return
        if (pointerEvent.type == PointerEventType.Press || pointerEvent.type == PointerEventType.Release) {
            touching = pointerEvent.changes.any { it.pressed && it.type == PointerType.Touch }
        }
    }

    override fun onCancelPointerInput() {
        touching = false
    }

    fun bind(next: ScrollableState) {
        if (state === next) return
        touching = false
        state = next
        if (isAttached) observeMotion()
    }

    override fun onAttach() {
        val host = requireView()
        view = host
        manager = host.context.getSystemService(AccessibilityManager::class.java)
        observeMotion()
    }

    override fun onDetach() {
        touching = false
        job?.cancel()
        job = null
        view = null
        manager = null
    }

    override fun onObservedReadsChanged() {
        if (isAttached) observeMotion()
    }

    private fun canBatch(): Boolean {
        val service = manager ?: return false
        return view?.isInTouchMode == true && service.isEnabled && !service.isTouchExplorationEnabled
    }

    private fun observeMotion() {
        job?.cancel()
        job = null
        var moving = false
        observeReads { moving = state.isScrollInProgress }
        if (!moving || !touching || !canBatch()) return
        job = coroutineScope.launch {
            while (state.isScrollInProgress) {
                delay(SampleMillis)
                if (!isAttached) break
                sample.intValue++
                if (!canBatch()) {
                    job = null
                    break
                }
            }
        }
    }

    override fun SemanticsPropertyReceiver.applySemantics() {
        // Foundation supplies the range on this same layout node. If the owner changes
        // or a parent cleared its semantics, leave the original contract untouched.
        val config = this as? SemanticsConfiguration ?: return
        val axis = when {
            SemanticsProperties.VerticalScrollAxisRange in config -> SemanticsProperties.VerticalScrollAxisRange
            SemanticsProperties.HorizontalScrollAxisRange in config -> SemanticsProperties.HorizontalScrollAxisRange
            else -> return
        }
        val original = config.getOrNull(axis) ?: return
        config[axis] = original.observingScroll(
            batching = { state.isScrollInProgress && job != null && canBatch() },
            tick = { sample.intValue },
        )
    }
}
