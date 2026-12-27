package silverpoetry.rainium.window

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.launch
import silverpoetry.rainium.browser.*
import kotlin.math.abs

/** Hit-test the original row, not the moving neighbours. A moving address
 * can be wider than every button. Use the user's pointer, not its centroid. */
internal data class DockDestination(val position: Int, val drop: DockDrop, val zone: DockZone? = null)

internal fun dockDestination(
    rail: ToolbarFit, bounds: List<Rect>, point: Offset, source: Int?, rtl: Boolean, margin: Float,
): DockDestination? {
    if (bounds.size != rail.cells.size || bounds.any { it.isEmpty }) return null
    val band = Rect(minOf(bounds.first().left, bounds.last().left), bounds.first().top,
        maxOf(bounds.first().right, bounds.last().right), bounds.first().bottom)
    if (!band.inflate(margin).contains(point)) return null
    val index = bounds.indices.minBy { i ->
        val cell = bounds[i]
        abs(point.x - point.x.coerceIn(cell.left, cell.right))
    }
    val cell = rail.cells[index]
    val box = bounds[index]
    val f = ((if (rtl) box.right - point.x else point.x - box.left) / box.width).coerceIn(0f, 1f)
    val from = rail.cells.indexOfFirst { it.position == source }
    if (from == index) return null
    if (cell.entry == null || from < 0 && (rail.cells.size >= rail.capacity || source != null)) {
        if (cell.command in Toolbar.anchors) return null
        return DockDestination(cell.position, DockDrop.REPLACE)
    }
    if (index == 0 && rail.navigationCount == 0 && f < .29f)
        return DockDestination(cell.position, DockDrop.BEFORE, DockZone.NAVIGATION)
    if (index == bounds.lastIndex && rail.toolCount == 0 && f > .71f)
        return DockDestination(cell.position, DockDrop.AFTER, DockZone.TOOLS)
    val before = when {
        cell.command == BrowserCommand.ADDRESS || from < 0 -> f < .5f
        cell.zone != rail.cells[from].zone && (f < .33f || f > .67f) -> f < .5f
        else -> from > index
    }
    return DockDestination(cell.position, if (before) DockDrop.BEFORE else DockDrop.AFTER)
}

internal class DockDrag(val original: Toolbar, val rail: ToolbarFit) {
    class Pick(val entry: MenuEntry, val source: Int?)
    val row = Array(rail.cells.size) { Rect.Zero }
    val palette = mutableMapOf<MenuEntry, Rect>()
    var removeArea = Rect.Zero
    var offset = Offset.Zero
    var pointer by mutableStateOf(Offset.Zero)
        private set
    var lifted by mutableStateOf<Pick?>(null)
        private set
    var result by mutableStateOf<Toolbar?>(null)
        private set
    var removing by mutableStateOf(false)
        private set
    private var originalBounds = emptyList<Rect>()
    private var target: DockDestination? = null

    fun at(point: Offset): Pick? {
        val cell = rail.cells.getOrNull(row.indexOfFirst { it.contains(point) })
        if (cell != null) return cell.entry?.let { Pick(it, cell.position) }
        val tool = palette.entries.firstOrNull { it.value.contains(point) }?.key ?: return null
        return Pick(tool, rail.hidden.firstOrNull { it.entry == tool }?.position)
    }

    fun begin(pick: Pick) {
        originalBounds = row.toList()
        lifted = pick
    }

    fun move(point: Offset, rtl: Boolean, margin: Float) {
        val pick = lifted ?: return
        pointer = point
        val inside = pick.source?.let { id -> rail.cells.firstOrNull { it.position == id } }
        val remove = inside != null && inside.command !in Toolbar.anchors && removeArea.contains(point)
        val next = if (remove) null else dockDestination(rail, originalBounds, point, pick.source, rtl, margin)
        if (next == target && remove == removing) return
        removing = remove
        target = next
        result = when {
            remove -> rail.dockEdit(original, null, requireNotNull(pick.source), DockDrop.REPLACE)
            next == null -> null
            else -> rail.dockEdit(original, pick.entry, next.position, next.drop, pick.source, next.zone)
        }
    }

    fun reset() {
        target = null
        result = null
        removing = false
        lifted = null
        originalBounds = emptyList()
    }
}

/** Gesture ownership stays at the editor root as cells regroup. Swapping
 * compositions, an interrupted gesture or an outside drop cannot save a preview. */
@Composable
internal fun Modifier.dockInput(
    drag: DockDrag, locked: Boolean, canPan: (Float) -> Boolean, commit: (Toolbar) -> Unit,
): Modifier {
    val haptic = LocalHapticFeedback.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val apply by rememberUpdatedState(commit)
    val scroll by rememberUpdatedState(canPan)
    return onGloballyPositioned { drag.offset = it.positionInRoot() }.pointerInput(drag, locked, rtl) {
        if (locked) return@pointerInput
        val margin = 12.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val pick = drag.at(down.position) ?: return@awaitEachGesture
            val inBar = pick.source != null && drag.rail.cells.any { it.position == pick.source }
            var owner = false
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.singleOrNull { it.id == down.id } ?: break
                    if (change.isConsumed || event.changes.any { it.id != down.id && it.pressed }) break
                    if (!owner) {
                        if (!change.pressed) break
                        val delta = change.position - down.position
                        if (delta.getDistance() < viewConfiguration.touchSlop) continue
                        if (!inBar && change.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis &&
                            abs(delta.y) > abs(delta.x) && scroll(delta.y)) break
                        drag.begin(pick)
                        owner = true
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    } else if (drag.lifted == null) break
                    drag.move(change.position, rtl, margin)
                    val released = change.changedToUp()
                    change.consume()
                    if (!change.pressed) {
                        if (released) drag.result?.let { apply(it) }
                        break
                    }
                }
            } finally {
                if (owner) drag.reset()
            }
        }
    }
}

/** The measured cell always owns its final target. Only its drawing translates. */
@Composable
internal fun Modifier.dockSlot(edit: DockEditing, index: Int): Modifier {
    val scope = rememberCoroutineScope()
    val slide = remember { Animatable(0f) }
    val placement = remember { mutableFloatStateOf(Float.NaN) }
    val drag = edit.drag
    return onPlaced {
        val x = it.positionInParent().x
        val old = placement.floatValue
        placement.floatValue = x
        if (old.isFinite() && x != old) {
            scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                val speed = slide.velocity
                slide.snapTo(slide.value + old - x)
                slide.animateTo(0f, spring(.87f, 510f), initialVelocity = speed)
            }
        }
    }.onGloballyPositioned {
        if (drag.lifted == null && index in drag.row.indices) {
            drag.row[index] = Rect(it.positionInRoot() - drag.offset, it.size.toSize())
        }
    }.graphicsLayer {
        translationX = slide.value
        alpha = if (drag.lifted?.entry != null && drag.lifted?.entry == edit.fit.cells[index].entry) .22f else 1f
    }
}
