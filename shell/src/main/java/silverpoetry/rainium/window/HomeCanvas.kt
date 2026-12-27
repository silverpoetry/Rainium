package silverpoetry.rainium.window

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag as trackDrag
import androidx.compose.foundation.layout.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.foundation.shape.RoundedCornerShape
import silverpoetry.rainium.design.EdgeScroll
import silverpoetry.rainium.design.ReorderViewport
import silverpoetry.rainium.design.rememberReorderViewport
import silverpoetry.rainium.design.reorderViewport
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import silverpoetry.rainium.design.reorderKeys
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.zIndex
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.design.ReorderMotion
import silverpoetry.rainium.design.rememberReorderMotion
import kotlin.math.abs
import kotlin.math.roundToInt

internal val HomeBlock.label get() = when (this) {
    HomeBlock.CLOCK -> "时钟与日期"
    HomeBlock.SEARCH -> "搜索框"
    HomeBlock.SITES -> "快捷网站"
}

private val rowStep = 24.dp
private const val RevealAfterHoldMillis = 650L

/** One geometry snapshot for hit testing, preview, accessibility and persistence. */
private class BlockSlots(
    val home: HomeLayout, val kind: ToolbarKind, val blocks: List<HomeBlock>,
    val sizes: IntArray, val height: Int, val top: Int, val spacing: Int, val step: Int
) {
    fun positions(value: HomeLayout) = HomePlacement.positions(
        blocks, sizes, height, top, spacing, value.anchors[kind].orEmpty())
    val rest = positions(home)
    fun center(index: Int) = rest[index] + sizes[index] * .5f
    fun candidate(index: Int, y: Float, insertion: Int? = null) = HomePlacement.drop(
        home, kind, blocks[index], y, blocks, sizes, height, top, spacing, step, insertion)

    // One accessibility action should always reach the next legal position, including
    // the other side of a neighbour in an otherwise full layout.
    fun next(index: Int, direction: Int): HomeLayout {
        var y = center(index)
        while (y > 0f && y < height) {
            y += direction * step
            val change = candidate(index, y)
            if (change != home && (positions(change)[index] - rest[index]) * direction > 0) return change
        }
        return home
    }
}

private data class DropRegion(val top: Int, val height: Int, val search: Boolean)

private class HomeDrag(
    val session: HomeEditSession, val motion: ReorderMotion, val viewport: ReorderViewport,
) {
    var measured: BlockSlots? = null
    private var start: BlockSlots? = null
    private var draft: HomeLayout? = null
    private var row: Int? = null
    private var rank = -1
    private var travel = Offset.Zero
    private var sinceDwell = Offset.Zero
    private var dwellStart = 0L
    private var revealing = false
    private var targets: HomeDragTargets? = null
    var canScroll = false
        private set
    var held by mutableIntStateOf(-1)
        private set
    var grab = TransformOrigin.Center
        private set
    private var startScroll = 0
    var origin = 0f
    var pointerY: Float? = null
        private set
    var marker by mutableStateOf<DropRegion?>(null)
        private set

    fun pick(index: Int, touch: Offset, width: Int): Boolean {
        val slots = measured ?: return false
        if (!session.canAdjust || !motion.pick(index)) return false
        viewport.stopReveal()
        startScroll = viewport.offset
        canScroll = false
        pointerY = origin + slots.rest[index] + touch.y
        start = slots
        row = null
        rank = -1
        travel = Offset.Zero
        resetDwell()
        targets = HomeDragTargets(index, slots.rest, slots.sizes, slots.step)
        grab = TransformOrigin((touch.x / width.coerceAtLeast(1)).coerceIn(0f, 1f),
            (touch.y / slots.sizes[index].coerceAtLeast(1)).coerceIn(0f, 1f))
        held = index
        session.begin(slots.blocks[index])
        return true
    }

    private fun resetDwell() {
        sinceDwell = Offset.Zero
        dwellStart = android.os.SystemClock.uptimeMillis()
        revealing = false
    }

    /** Do not pan on pickup or a fly-by. A deliberate hold over a tall
     * neighbour exposes the vacancy without selecting another neighbour. */
    fun revealOnHold(): Int {
        val goal = marker ?: return 0
        val slots = start ?: return 0
        if (draft == slots.home || android.os.SystemClock.uptimeMillis() - dwellStart < RevealAfterHoldMillis)
            return 0
        val inset = slots.step / 2
        val distance = viewport.distanceToReveal(goal.top - inset, goal.height + 2 * inset)
        if (distance != 0) revealing = true
        return distance
    }

    fun move(index: Int, delta: Offset, scrolling: Boolean = false) {
        val slots = start ?: return
        if (held != index || motion.source != index || motion.settling) return
        if (!scrolling) {
            pointerY = pointerY?.plus(delta.y)
            sinceDwell += delta
            if (sinceDwell.getDistance() >= slots.step / 5f) resetDwell()
        }
        travel += delta
        if (!scrolling && abs(travel.y) > slots.step / 3f) canScroll = true
        val h = slots.sizes[index]
        val rawTop = slots.rest[index] + travel.y
        // Every input updates exactly one layer, even over an occupied slot, within the
        // original grid cell or beyond an edge. Keep at least half the card in the canvas.
        val center = (rawTop + h * .5f).coerceIn(0f, slots.height.toFloat())
        val top = center - h * .5f
        motion.follow(Offset(travel.x, top - slots.rest[index]))
        if (revealing) return
        // The grid owns only the vacancy. Never animate the held card to that vacancy.
        val tick = if (abs(top - slots.rest[index]) < slots.step * .5f) null
            else (top / slots.step).roundToInt()
        val insertion = targets?.move(center) ?: return
        if (tick == row && insertion == rank) return
        row = tick
        rank = insertion
        val candidate = slots.candidate(index, center, insertion)
        if (draft == candidate) return
        val y = slots.positions(candidate)
        resetDwell()
        draft = candidate
        marker = DropRegion(y[index], h, slots.blocks[index] == HomeBlock.SEARCH)
        motion.preview(insertion) { Offset(0f, (y[it] - slots.rest[it]).toFloat()) }
    }

    fun finish(index: Int, commit: Boolean) {
        val slots = start ?: return
        if (motion.source != index || motion.settling) return
        held = -1
        targets = null
        val block = slots.blocks[index]
        fun complete(value: HomeLayout?) {
            marker = null
            pointerY = null
            start = null
            draft = null
            session.finish(block, value?.takeIf { slots.home == session.draft })
        }
        val goal = marker
        if (!commit) viewport.restore(startScroll)
        else if (canScroll && goal != null && draft != slots.home) viewport.reveal(goal.top, slots.sizes[index])
        if (!commit || goal == null) motion.cancel { complete(null) }
        else motion.finish(Offset(0f, (goal.top - slots.rest[index]).toFloat())) { complete(draft) }
    }

    fun restore(previous: HomeLayout, complete: () -> Unit): Boolean {
        val slots = measured ?: return false
        if (previous.copy(anchors = slots.home.anchors) != slots.home) return false
        val y = slots.positions(previous)
        val index = y.indices.maxByOrNull { abs(y[it] - slots.rest[it]) } ?: return false
        if (y[index] == slots.rest[index] || !motion.pick(index)) return false
        val block = slots.blocks[index]
        session.begin(block)
        fun shift(i: Int) = Offset(0f, (y[i] - slots.rest[i]).toFloat())
        motion.preview(index, ::shift)
        viewport.reveal(y[index], slots.sizes[index])
        motion.finish(shift(index)) {
            session.finish(block, null)
            complete()
        }
        return true
    }

    fun dispose() {
        session.dragging?.let { session.finish(it, null) }
    }
}

private fun Modifier.homeVacancy(drag: HomeDrag) = drawBehind {
    val goal = drag.marker ?: return@drawBehind
    val point = Offset(0f, goal.top.toFloat())
    val slot = Size(size.width, goal.height.toFloat())
    val radius = CornerRadius(if (goal.search) 36.dp.toPx() else 26.dp.toPx())
    drawRoundRect(Color.White.copy(alpha = .115f), point, slot, radius)
}

/** Both browsing and editing decode exactly the same per-device anchors. */
@Composable
internal fun HomeCanvas(
    modifier: Modifier, blocks: List<HomeBlock>, layout: HomeLayout, kind: ToolbarKind,
    top: Dp, gap: Dp, resumeSpace: Dp, editor: HomeEditSession?, beginEditing: (() -> HomeEditSession?)?,
    content: @Composable (HomeBlock, ReorderViewport) -> Unit,
) {
    val viewport = rememberReorderViewport()
    val drag = if (editor == null) null else {
        val size = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
        val motion = rememberReorderMotion(blocks.size, listOf(editor, kind, size, blocks), elastic = true)
        remember(editor, motion, viewport) { HomeDrag(editor, motion, viewport) }.also {
            DisposableEffect(it) {
                editor.restorePlacement = it::restore
                onDispose {
                    editor.restorePlacement = null
                    it.dispose()
                }
            }
            EdgeScroll(viewport, motion, { it.pointerY }, { it.canScroll }, it::revealOnHold) { delta ->
                it.move(motion.source, Offset(0f, delta), scrolling = true)
            }
        }
    }
    // Keep the command strip outside the scrolling canvas. The content height
    // stays identical between display and edit, including on short windows.
    // Clip only at the window, not at the widget's edge. A diagonal drag needs
    // both lateral gutters, including when a tablet centres a narrow column.
    val column = Modifier.padding(horizontal = 20.dp).wrapContentWidth()
        .widthIn(max = 564.dp).fillMaxWidth()
    // Only the bottom-bar layout still has a row of editing controls above the widgets.
    val header = if (kind == ToolbarKind.TABLET) 12.dp else 60.dp
    val canvas = if (drag == null) {
        modifier.reorderViewport(viewport).then(column).padding(top = header, bottom = 22.dp)
    } else {
        modifier.padding(top = header).reorderViewport(viewport).then(column).padding(bottom = 22.dp)
            .homeVacancy(drag).onGloballyPositioned { drag.origin = it.positionInRoot().y }
    }
    Layout(
        modifier = canvas,
        content = {
            for ((index, block) in blocks.withIndex()) key(block) {
                // The input node never translates. Only its visual child moves, exactly
                // like a site tile. This also keeps scroll, hit testing and grab offsets apart.
                val holder = Modifier.dragBlock(index, block, kind, drag, beginEditing)
                Box(Modifier.fillMaxWidth().then(holder)) {
                    val frame = if (drag == null) Modifier else Modifier.blockEditor(index, block, drag)
                    val visual = if (drag == null) Modifier else Modifier.blockLayer(index, block, drag)
                    val sites = block == HomeBlock.SITES
                    Box(Modifier.fillMaxWidth().then(visual).then(if (sites) frame else Modifier)) {
                        content(block, viewport)
                        if (drag != null && !sites) Box(Modifier.matchParentSize().then(frame))
                    }
                }
            }
        },
    ) { measurables, constraints ->
        val children = measurables.map { it.measure(constraints.copy(minHeight = 0)) }
        val sizes = IntArray(children.size) { children[it].height }
        val spacing = gap.roundToPx()
        val height = maxOf(constraints.minHeight, sizes.sum() + spacing * (sizes.size - 1))
        val origin = (top - header).roundToPx().coerceAtLeast(0)
        val slots = BlockSlots(layout, kind, blocks, sizes, height, origin, spacing, rowStep.roundToPx().coerceAtLeast(1))
        drag?.measured = slots
        // The asynchronous restore offer is a floating control, never a new
        // coordinate system for saved anchors. Extend only the scroll tail.
        val scrollHeight = homeScrollHeight(height, slots.rest, sizes, resumeSpace.roundToPx())
        layout(constraints.maxWidth, scrollHeight) {
            children.forEachIndexed { index, item ->
                item.placeRelative(0, slots.rest[index])
            }
        }
    }
}

internal fun homeScrollHeight(height: Int, offsets: IntArray, sizes: IntArray, clearance: Int): Int {
    if (clearance <= 0) return height
    val bottom = offsets.indices.maxOfOrNull { offsets[it] + sizes[it] } ?: return height
    return maxOf(height, bottom + clearance)
}

@Composable
private fun Modifier.blockEditor(index: Int, block: HomeBlock, drag: HomeDrag): Modifier {
    val editor = drag.session
    val moving = drag.motion.source == index
    var focused by remember { mutableStateOf(false) }
    fun nudge(direction: Int): Boolean {
        if (!editor.canAdjust || drag.motion.active) return false
        val slots = drag.measured ?: return false
        val changed = slots.next(index, direction)
        if (changed == slots.home || !drag.motion.pick(index)) return false
        editor.begin(block)
        val y = slots.positions(changed)
        fun shift(i: Int) = Offset(0f, (y[i] - slots.rest[i]).toFloat())
        drag.motion.preview(index, ::shift)
        drag.viewport.reveal(y[index], slots.sizes[index])
        drag.motion.finish(shift(index)) { editor.finish(block, changed) }
        return true
    }
    val actions: SemanticsPropertyReceiver.() -> Unit = {
        contentDescription = block.label
        customActions = listOf(
            CustomAccessibilityAction("上移") { nudge(-1) },
            CustomAccessibilityAction("下移") { nudge(1) },
        )
    }
    val outline = RoundedCornerShape(if (block == HomeBlock.SEARCH) 36.dp else 22.dp)
    // A keyboard focus ring is transient. Touch editing never outlines every widget.
    val keyboard = androidx.compose.ui.platform.LocalInputModeManager.current.inputMode ==
        androidx.compose.ui.input.InputMode.Keyboard
    val focusRing = if (focused && keyboard && !moving && editor.sheet == null && editor.editing == null)
        Modifier.border(2.dp, Color.White, outline) else Modifier
    return then(focusRing)
        .onFocusChanged { focused = it.isFocused }
        .reorderKeys(vertical = true, ::nudge)
        .clickable(enabled = !editor.busy, onClickLabel = "编辑") {
            if (editor.canAdjust) editor.inspect(block)
        }
        .then(if (block == HomeBlock.SITES) Modifier.semantics(properties = actions)
            else Modifier.clearAndSetSemantics(actions))
}

/** One pointer stream can straddle viewing and editing. The editor needs the
 * measured grid before it can lift a card. Preserve motion in that brief interval. */
private class WidgetPickup(private val index: Int) {
    var origin = Offset.Zero
    private var start: Offset? = null
    private var sessionKey: Any? = null
    private var released = false
    private var width = 0
    private var pending = Offset.Zero
    private var owner: HomeDrag? = null

    fun begin(session: HomeEditSession, point: Offset, width: Int, delta: Offset) {
        sessionKey = session.pickupKey
        released = false
        this.width = width
        start = point
        pending = delta
    }

    fun attach(drag: HomeDrag) {
        val point = start ?: return
        if (sessionKey !== drag.session.pickupKey) {
            finish(false)
            return
        }
        if (!drag.pick(index, point, width)) return
        start = null
        owner = drag
        drag.move(index, pending)
        if (released) finish(true)
    }

    fun move(delta: Offset) {
        val active = owner
        if (active == null) pending += delta else active.move(index, delta)
    }

    fun finish(drop: Boolean) {
        // A quick drag can pick up, move and release before the editor's
        // first layout. Apply it once to that exact session when it attaches.
        if (drop && start != null && pending != Offset.Zero) {
            released = true
            return
        }
        start = null
        released = false
        sessionKey = null
        owner?.finish(index, drop)
        owner = null
    }
}

private suspend fun AwaitPointerEventScope.awaitWidgetMove(
    down: PointerInputChange, onTile: Boolean, drag: HomeDrag,
): PointerInputChange? {
    val take: (PointerInputChange, Offset) -> Unit = { change, _ ->
        val movement = change.position - down.position
        val pan = onTile && drag.viewport.takesPan(movement.x, movement.y)
        if (!pan && drag.session.canAdjust && !drag.motion.active) change.consume()
    }
    // Keep individual tiles available for scrolling and ordering. The space
    // between rows belongs to the whole widget, even when the list is tall.
    if (onTile) return awaitTouchSlopOrCancellation(down.id, take)
    var completed = false
    val change = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
        val first = awaitTouchSlopOrCancellation(down.id, take)
        completed = true
        first
    }
    // An ordinary up/cancel returns null too. Only an actual timeout can arm a hold.
    return if (completed) change else currentEvent.changes.firstOrNull { it.id == down.id && it.pressed }
}

/** Keep the input node alive across the change of mode. Shortcut tiles have
 * their own long-press gesture. In edit mode moving a whole row needs no hold. */
@Composable
private fun Modifier.dragBlock(index: Int, block: HomeBlock, kind: ToolbarKind,
                               drag: HomeDrag?, beginEditing: (() -> HomeEditSession?)?): Modifier {
    val haptic = LocalHapticFeedback.current
    val current by rememberUpdatedState(drag)
    val enter by rememberUpdatedState(beginEditing)
    val sites = block == HomeBlock.SITES
    val enabled = if (drag != null) !drag.session.busy else beginEditing != null
    val pickup = remember(index, kind) { WidgetPickup(index) }
    return zIndex(if (drag?.motion?.source == index) 1f else 0f)
        .pointerInput(pickup, enabled) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val editor = current
                val first = if (editor == null) {
                    // An icon or folder consumes its own DOWN. Empty grid cells
                    // and gutters can lift the complete widget on this contact.
                    if (sites && down.isConsumed) return@awaitEachGesture
                    if (sites || block == HomeBlock.CLOCK) down.consume()
                    awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                } else {
                    val onTile = sites && editor.session.tileSlots?.occupies(pickup.origin + down.position) == true
                    awaitWidgetMove(down, onTile, editor) ?: return@awaitEachGesture
                }
                val session = editor?.session ?: enter?.invoke() ?: return@awaitEachGesture
                if (!session.canAdjust) return@awaitEachGesture
                var dropped = false
                try {
                    if (editor == null) session.toolsReady = false
                    pickup.begin(session, down.position, size.width, first.position - down.position)
                    if (editor != null) pickup.attach(editor)
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    dropped = trackDrag(first.id) {
                        pickup.move(it.positionChange())
                        it.consume()
                    }
                    if (dropped) currentEvent.changes.firstOrNull { it.changedToUp() }?.let { up ->
                        // drag() stops on UP and only delivers MOVE samples.
                        val last = up.positionChange()
                        if (last != Offset.Zero) pickup.move(last)
                        up.consume()
                    }
                } finally {
                    pickup.finish(dropped)
                }
            }
        }
        .then(if (drag == null) Modifier else Modifier.onGloballyPositioned {
            if (sites) pickup.origin = it.positionInRoot()
            pickup.attach(drag)
        })
}

@Composable
private fun Modifier.blockLayer(index: Int, block: HomeBlock, drag: HomeDrag): Modifier {
    val lift by animateFloatAsState(if (drag.held == index) 1f else 0f, spring(.79f, 420f), label = "Widget lift")
    return graphicsLayer {
        val shift = drag.motion.offset(index)
        translationX = shift.x
        translationY = shift.y
        transformOrigin = if (lift > 0f) drag.grab else TransformOrigin.Center
        scaleX = 1f + .052f * lift
        scaleY = scaleX
    }.drawWithCache {
        val surface = if (block == HomeBlock.SITES) Brush.verticalGradient(
            listOf(Color.White.copy(alpha = .19f), Color.White.copy(alpha = .08f))
        ) else null
        val radius = CornerRadius(26.dp.toPx())
        onDrawBehind {
            if (surface != null && lift > 0f) {
                // Centre the lifted surface on the icons as the captions fade.
                drawRoundRect(surface, topLeft = Offset(0f, -10.dp.toPx()), size = size,
                    cornerRadius = radius, alpha = lift.coerceAtMost(1f))
            }
        }
    }
}
