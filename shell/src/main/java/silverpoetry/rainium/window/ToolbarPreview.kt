package silverpoetry.rainium.window

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.design.ReorderSlots
import silverpoetry.rainium.design.reorderKeys
import silverpoetry.rainium.design.reorderSlot

internal sealed interface BarEditing {
    val selected: Int
    val empty: Int
    val free: Boolean
}

internal class ToolArrival(val index: Int, val keyboard: Boolean = false)

/** Edit affordances only. The live control still supplies its geometry,
 * glyph, label, enabled tint, site status and any installed extension. */
internal class ToolEditing(
    val drag: ReorderSlots,
    val columns: Int,
    val menu: Boolean,
    override val selected: Int,
    override val empty: Int,
    val enabled: Boolean,
    val arrival: ToolArrival?,
    val arrived: (ToolArrival) -> Unit,
    val pick: (Int) -> Unit,
    val remove: (Int) -> Unit,
    val move: (from: Int, to: Int, keyboard: Boolean) -> Unit,
) : BarEditing {
    override val free get() = enabled && !drag.motion.active
    fun drop(from: Int, to: Int) { if (from != to) move(from, to, false) }
    fun tap(index: Int) {
        if (free) pick(index)
    }
}

@Composable
internal fun Modifier.draggableTool(edit: BarEditing?, i: Int, glyph: Dp): Modifier {
    if (edit == null) return this
    if (edit is DockEditing) return dockSlot(edit, i)
    check(edit is ToolEditing)
    return reorderSlot(i, edit.drag, longPress = false, enabled = edit.enabled && edit.drag.movable(i),
        commit = edit::drop, glyphCenter = glyph)
}

@Composable
internal fun Modifier.selectableTool(edit: BarEditing, i: Int, label: String, removable: Boolean): Modifier {
    if (edit is DockEditing) return dockButton(edit, i, label, removable)
    check(edit is ToolEditing)
    val drag = edit.drag
    val last = drag.motion.count - 1
    val position = (if (edit.menu) "菜单位置 " else "工具栏位置 ") + (i + 1) + "，" + label
    val active = if (drag.source >= 0) i == drag.source else i == edit.selected || i == edit.empty
    val accent = MaterialTheme.colorScheme.primary
    val target = edit.arrival?.takeIf { it.index == i }
    var cell = toolArrival(target, edit.arrived).reorderKeys(vertical = false) { step ->
        edit.free && drag.insert(i, i + step) { from, to -> edit.move(from, to, true) }
    }
    if (edit.menu) cell = cell.reorderKeys(vertical = true) { step ->
        val to = i + step * edit.columns
        edit.free && to >= 0 && to / edit.columns <= last / edit.columns &&
            drag.insert(i, minOf(to, last)) { from, dest -> edit.move(from, dest, true) }
    }
    // Paint on the control itself, including an opaque address surface.
    // The animation never affects measurement, gestures or neighbouring cells.
    val amount = animateFloatAsState(if (active) 1f else 0f, tween(155), label = "Tool selection")
    return cell.drawWithContent {
        drawContent()
        val alpha = amount.value
        if (alpha > 0f) drawRoundRect(accent, cornerRadius = CornerRadius(16.dp.toPx()), alpha = .16f * alpha)
    }
        .clickable(enabled = edit.enabled, role = Role.Button) { edit.tap(i) }
        .semantics {
            contentDescription = position
            selected = active
            if (edit.free) customActions = buildList {
                if (drag.permits(i, i - 1)) add(CustomAccessibilityAction("前移") { drag.insert(i, i - 1, edit::drop) })
                if (drag.permits(i, i + 1)) add(CustomAccessibilityAction("后移") { drag.insert(i, i + 1, edit::drop) })
                if (removable) add(CustomAccessibilityAction("移除") { edit.remove(i); true })
            }
        }
}

@Composable
internal fun Modifier.toolArrival(request: ToolArrival?, done: (ToolArrival) -> Unit): Modifier {
    if (request == null) return this
    val focus = remember { FocusRequester() }
    val bring = remember { BringIntoViewRequester() }
    val pulse = remember(request) { Animatable(1f) }
    val ink = MaterialTheme.colorScheme.primary
    LaunchedEffect(request) {
        try {
            if (request.keyboard) focus.requestFocus()
            bring.bringIntoView()
            pulse.animateTo(0f, tween(640))
        } finally { done(request) }
    }
    return focusRequester(focus).bringIntoViewRequester(bring).drawBehind {
        drawRoundRect(ink, cornerRadius = CornerRadius(16.dp.toPx()), alpha = .20f * pulse.value)
    }
}
