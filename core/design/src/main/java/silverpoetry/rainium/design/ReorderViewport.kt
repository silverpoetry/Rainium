package silverpoetry.rainium.design

import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal fun revealOffset(current: Int, span: Int, limit: Int, top: Int, height: Int): Int {
    if (span <= 0 || limit <= 0 || height <= 0 || limit == Int.MAX_VALUE) return current
    val bottom = top + height
    if (height <= span && top >= current && bottom <= current + span) return current
    if (height > span && bottom > current && top < current + span) return current
    val center = if (height <= span) top + height / 2 else if (bottom <= current) bottom else top
    val offset = (center - span / 2).coerceIn(0, limit)
    // Keep an adjacent header or trailing row intact near the ends, but only
    // when the entire destination still fits after aligning the viewport.
    if (offset < span / 6 && bottom <= span) return 0
    if (limit - offset < span / 6 && top >= limit) return limit
    return offset
}

/** One viewport may contain several independent drag targets, e.g. a site inside a
 * moving block. Only the owner of the current pointer starts an edge scroll. */
@Stable
class ReorderViewport internal constructor(internal val scroll: ScrollState, private val scope: CoroutineScope) {
    private var revealJob: Job? = null
    internal var bounds = Rect.Zero

    /** Scroll only when the destination would disappear. A very tall group can
     * already occupy the viewport, in which case leave the user's context alone. */
    fun distanceToReveal(top: Int, height: Int): Int {
        val current = scroll.value
        return revealOffset(current, scroll.viewportSize, scroll.maxValue, top, height) - current
    }

    val offset get() = scroll.value

    fun reveal(top: Int, height: Int) = restore(scroll.value + distanceToReveal(top, height))

    /** Cancellation restores the viewport at pickup, even for an item taller than the window. */
    fun restore(offset: Int) {
        val target = offset.coerceIn(0, scroll.maxValue)
        if (target == scroll.value) return
        revealJob?.cancel()
        revealJob = scope.launch { scroll.animateScrollTo(target, tween(ReorderMillis)) }
    }

    fun stopReveal() {
        revealJob?.cancel()
        revealJob = null
    }

    /** In a tall grid a vertical pan must reach the other shortcuts. At its
     * scroll limit the next drag can pick up the entire group. */
    fun takesPan(dx: Float, dy: Float): Boolean = kotlin.math.abs(dy) > kotlin.math.abs(dx) &&
        (if (dy < 0f) scroll.canScrollForward else scroll.canScrollBackward)

    internal fun factor(pointerY: Float, band: Float): Float {
        val box = bounds
        if (box.isEmpty) return 0f
        val edge = minOf(band, box.height / 3)
        val nearest = pointerY.coerceIn(box.top + edge, box.bottom - edge)
        return ((pointerY - nearest) / edge).coerceIn(-1f, 1f)
    }
}

@Composable
fun rememberReorderViewport(): ReorderViewport {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    return remember(scroll, scope) { ReorderViewport(scroll, scope) }
}

fun Modifier.reorderViewport(viewport: ReorderViewport) =
    onGloballyPositioned { viewport.bounds = it.boundsInRoot() }.browserVerticalScroll(viewport.scroll)

/** Translation is in content coordinates. Only the distance the scroller actually
 * consumed should be added to it. Keep the pointer fixed in root coordinates. */
@Composable
fun EdgeScroll(
    viewport: ReorderViewport?, motion: ReorderMotion,
    pointerY: () -> Float?, armed: () -> Boolean, reveal: (() -> Int)? = null, onScroll: (Float) -> Unit,
) {
    if (viewport == null) return
    ScrollWhileDragging(viewport.scroll, motion, { edge ->
        pointerY()?.let { y ->
            if (!armed()) return@let 0f
            val manual = viewport.factor(y, edge)
            if (manual != 0f || reveal == null) manual
            else (reveal() / edge).coerceIn(-1f, 1f)
        }
    }, onScroll)
}

@Composable
fun ScrollWhileDragging(
    scroll: ScrollState, motion: ReorderMotion,
    factor: (edge: Float) -> Float?, onScroll: (Float) -> Unit,
) {
    if (!motion.active || motion.settling) return
    val speedRatio by rememberUpdatedState(factor)
    val adjust by rememberUpdatedState(onScroll)
    val density = LocalDensity.current
    LaunchedEffect(motion, scroll, density) {
        val edge = with(density) { 54.dp.toPx() }
        val speed = with(density) { 580.dp.toPx() }
        var previous = withFrameNanos { it }
        while (isActive && motion.active && !motion.settling) {
            val now = withFrameNanos { it }
            val elapsed = (now - previous).coerceIn(0L, 40_000_000L) / 1_000_000_000f
            previous = now
            val rate = speedRatio(edge) ?: break
            val distance = rate * elapsed * speed
            if (distance == 0f || motion.settling) continue
            val before = scroll.value
            scroll.scrollBy(distance)
            val actual = scroll.value - before
            if (actual != 0 && !motion.settling) adjust(actual.toFloat())
        }
    }
}
