package silverpoetry.rainium.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag as trackDrag
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex

/** Insert, do not swap. The destination of every stationary item is a pure function
 * of the original order and the single open slot. */
internal fun slotAfterMove(index: Int, from: Int, to: Int): Int = when {
    index == from -> to
    from < index && index <= to -> index - 1
    to <= index && index < from -> index + 1
    else -> index
}

internal fun <T> permutation(before: List<T>, after: List<T>): IntArray? {
    if (before.size != after.size) return null
    val used = BooleanArray(before.size)
    val map = IntArray(before.size)
    for (i in before.indices) {
        val to = after.indices.firstOrNull { !used[it] && before[i] == after[it] } ?: return null
        used[to] = true
        map[i] = to
    }
    return map
}

/** Empty cells after the final item are a drop at the end of the grid.
 * Outside the grid is cancellation. Derive the trailing edge from measured cells
 * so right-to-left layouts and compact windows need no separate column math. */
internal fun destinationAt(slots: Array<Rect>, point: Offset, margin: Float, vertical: Boolean): Int {
    val nearest = slots.indices.minByOrNull { i ->
        val gap = slots[i].center - point
        if (vertical) kotlin.math.abs(gap.y) else gap.getDistanceSquared()
    } ?: return -1
    if (slots[nearest].inflate(margin).contains(point)) return nearest
    val last = slots.last()
    if (vertical || point.y < last.top - margin || point.y >= last.bottom + margin) return -1
    val start = slots.first()
    if (last.top <= start.top) return -1
    val right = slots.maxOf { it.right }
    val left = slots.minOf { it.left }
    val after = if (start.left <= left + 1f) point.x >= last.right && point.x < right + margin
        else point.x <= last.left && point.x > left - margin
    return if (after) slots.lastIndex else -1
}

@Stable
class ReorderSlots internal constructor(
    val motion: ReorderMotion, val vertical: Boolean, internal val horizontalRow: Boolean = false,
    private val allowed: ((Int, Int) -> Boolean)? = null,
    private val positions: ((Int, Int) -> IntArray)? = null,
) {
    fun permits(from: Int, to: Int): Boolean = from in slots.indices && to in slots.indices &&
        from != to && (allowed == null || allowed.invoke(from, to))

    fun movable(index: Int): Boolean = allowed == null || slots.indices.any { permits(index, it) }
    init { require(!vertical || !horizontalRow) }
    private var line: RowInsertion? = null
    private var projection: IntArray? = null
    private val slots = Array(motion.count) { Rect.Zero }
    private var frozen = emptyArray<Rect>()
    private var travelled = false
    internal val canScroll get() = travelled
    internal var pointerY: Float? = null
        private set
    private var touchMargin = 0f
    val source get() = motion.source
    val target get() = motion.target

    internal fun record(i: Int, bounds: Rect) { slots[i] = bounds }

    /** Parent drags may claim a gutter without stealing a hold from a tile. */
    fun occupies(pointInRoot: Offset): Boolean = slots.any { it.contains(pointInRoot) }

    internal fun pick(i: Int, touch: Offset? = null): Boolean {
        if (slots.any { it.isEmpty } || !motion.pick(i)) return false
        projection = null
        frozen = slots.copyOf()
        line = if (horizontalRow) RowInsertion(frozen) else null
        pointerY = touch?.let { frozen[i].top + it.y }
        travelled = false
        return true
    }

    private fun displacement(index: Int, to: Int): Offset {
        line?.let { return it.move(index, source, to) }
        val dest = projection?.get(index) ?: slotAfterMove(index, source, to)
        if (positions != null) return frozen[dest].center - frozen[index].center
        if (dest == index) return Offset.Zero
        val start = frozen[index]
        val end = frozen[dest]
        if (!vertical) return end.topLeft - start.topLeft
        val item = frozen[source]
        val shift = when {
            index == source && to > source -> end.bottom - start.bottom
            index == source -> end.top - start.top
            dest > index -> item.height + (end.top - start.bottom)
            else -> -(item.height + (start.top - end.bottom))
        }
        return Offset(0f, shift)
    }

    internal fun move(delta: Offset, margin: Float) {
        if (!motion.active || motion.settling) return
        touchMargin = margin
        pointerY = pointerY?.plus(delta.y)
        shift(delta, margin)
    }

    internal fun scrolled(dy: Float) {
        if (motion.active && !motion.settling) shift(Offset(0f, dy), touchMargin)
    }

    private fun shift(delta: Offset, margin: Float) {
        val shift = motion.offset(source) + when {
            vertical -> Offset(0f, delta.y)
            horizontalRow -> Offset(delta.x, 0f)
            else -> delta
        }
        if (shift.getDistance() > margin) travelled = true
        motion.follow(shift)
        val center = frozen[source].center + shift
        val candidate = line?.destination(source, shift.x, margin)
            ?: destinationAt(frozen, center, margin, vertical)
        val destination = if (candidate == source || permits(source, candidate)) candidate else -1
        if (destination == target) return
        projection = if (destination < 0) null else positions?.invoke(source, destination)
        motion.preview(destination) { displacement(it, if (destination < 0) source else destination) }
    }

    /** Animate undo and reset when they only move existing items. Match repeated
     * empty cells in order. A changed set of items belongs to the add/remove UI. */
    fun <T> rearrange(before: List<T>, after: List<T>, commit: () -> Unit): Boolean {
        if (before.size != slots.size || after.size != slots.size || before == after || vertical) return false
        val destinations = permutation(before, after) ?: return false
        val from = destinations.indices.maxByOrNull { kotlin.math.abs(destinations[it] - it) } ?: return false
        if (!pick(from)) return false
        val rowOffsets = line?.rearrange(destinations)
        fun shift(i: Int) = rowOffsets?.get(i) ?: (frozen[destinations[i]].topLeft - frozen[i].topLeft)
        motion.preview(destinations[from], ::shift)
        motion.finish(shift(from), commit)
        return true
    }

    /** Keyboard, two-tap and accessibility actions use the same insertion path. */
    fun insert(from: Int, to: Int, commit: (Int, Int) -> Unit): Boolean {
        if (!permits(from, to) || !pick(from)) return false
        projection = positions?.invoke(from, to)
        motion.preview(to) { displacement(it, to) }
        finish(commit)
        return true
    }

    internal fun finish(commit: (Int, Int) -> Unit) {
        if (!motion.active || motion.settling) return
        val from = source
        val to = target
        if (to < 0 || (to == from && travelled)) motion.cancel()
        else motion.finish(displacement(from, to)) { commit(from, to) }
    }
}

@Composable
fun rememberReorderSlots(
    count: Int, identity: Any?, vertical: Boolean = false, viewport: ReorderViewport? = null,
    elastic: Boolean = false, horizontalRow: Boolean = false,
    positions: ((from: Int, to: Int) -> IntArray)? = null,
    allowed: ((from: Int, to: Int) -> Boolean)? = null,
): ReorderSlots {
    val motion = rememberReorderMotion(count, identity, elastic)
    val slots = remember(motion, vertical, horizontalRow, allowed, positions) {
        ReorderSlots(motion, vertical, horizontalRow, allowed, positions)
    }
    EdgeScroll(viewport, motion, { slots.pointerY }, { slots.canScroll }, onScroll = slots::scrolled)
    return slots
}

/** A list row has a trailing grip, a tool has a central glyph. Elsewhere a
 * vertical swipe scrolls. A hold anywhere can still lift the item. */
private suspend fun PointerInputScope.detectReorder(
    layoutDirection: LayoutDirection, glyphCenter: Dp?, start: (Offset) -> Unit,
    finish: () -> Unit, cancel: () -> Unit, move: (PointerInputChange, Offset) -> Unit,
) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    val distance = if (layoutDirection == LayoutDirection.Ltr) size.width - down.position.x else down.position.x
    val handle = if (glyphCenter == null) distance <= 48.dp.toPx()
        else kotlin.math.abs(down.position.y - glyphCenter.toPx()) <= 24.dp.toPx()
    var resolved = false
    val crossing = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
        val first = awaitTouchSlopOrCancellation(down.id) { change, _ ->
            val delta = change.position - down.position
            if (handle || (glyphCenter != null && kotlin.math.abs(delta.x) > kotlin.math.abs(delta.y)))
                change.consume()
        }
        resolved = true
        first
    }
    val pressed = if (resolved) crossing else currentEvent.changes.firstOrNull { it.id == down.id && it.pressed }
    if (pressed == null) return@awaitEachGesture
    // Do not discard the distance used to classify the gesture.
    start(down.position)
    var released = false
    try {
        val initial = pressed.position - down.position
        if (initial != Offset.Zero) move(pressed, initial)
        released = trackDrag(pressed.id) { move(it, it.positionChange()) }
        if (released) currentEvent.changes.forEach {
            if (it.id == pressed.id && it.changedToUp()) {
                val last = it.positionChange()
                if (last != Offset.Zero) move(it, last)
                it.consume()
            }
        }
    } finally {
        if (released) finish() else cancel()
    }
}


/** Input and hit testing stay on the original cell; the drawn layer follows the finger. */
@Composable
fun Modifier.reorderSlot(
    index: Int, slots: ReorderSlots, longPress: Boolean,
    enabled: Boolean, commit: (Int, Int) -> Unit,
    marker: Color = MaterialTheme.colorScheme.primary, glyphCenter: Dp? = null,
): Modifier {
    val motion = slots.motion
    val apply by rememberUpdatedState(commit)
    val feedback = LocalHapticFeedback.current
    val direction = LocalLayoutDirection.current
    val lifted = motion.source == index
    val onHome = motion.elastic
    val lift by animateFloatAsState(if (lifted && !motion.settling) (if (onHome) 1.105f else 1.045f) else 1f,
        if (onHome) androidx.compose.animation.core.spring(.78f, 445f) else tween(135), label = "Reorder lift")
    return onGloballyPositioned {
        slots.record(index, Rect(it.positionInRoot(), it.size.toSize()))
    }.zIndex(if (lifted) 1f else 0f)
        .pointerInput(slots, index, enabled, longPress, direction, glyphCenter) {
            if (!enabled) return@pointerInput
            var owner = false
            val start: (Offset) -> Unit = {
                owner = slots.pick(index, it)
                if (owner) feedback.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            val stop: () -> Unit = { if (owner && index == slots.source) slots.finish(apply) }
            val cancel: () -> Unit = { if (owner && index == slots.source) motion.cancel() }
            val drag: (PointerInputChange, Offset) -> Unit = { change, delta ->
                if (owner && slots.source == index) {
                    change.consume()
                    slots.move(delta, 14f * density)
                }
            }
            if (longPress && !slots.vertical) detectDragGesturesAfterLongPress(start, stop, cancel, drag)
            else detectReorder(direction, glyphCenter, start, stop, cancel, drag)
        }
        .drawBehind {
            if (!slots.horizontalRow && motion.target == index && !motion.settling && motion.target != motion.source) {
                val inset = 4.dp.toPx()
                if (size.minDimension > 2 * inset) {
                    val point = Offset(inset, inset)
                    val slot = Size(size.width - 2 * inset, size.height - 2 * inset)
                    val radius = CornerRadius(16.dp.toPx())
                    drawRoundRect(marker.copy(alpha = if (onHome) .14f else .10f), point, slot, radius)
                    if (!onHome) drawRoundRect(marker.copy(alpha = .48f), point, slot, radius,
                        style = Stroke(1.2.dp.toPx()))
                }
            }
        }
        .graphicsLayer {
            val shift = motion.offset(index)
            translationX = shift.x
            translationY = shift.y
            scaleX = lift
            scaleY = scaleX
        }
}
