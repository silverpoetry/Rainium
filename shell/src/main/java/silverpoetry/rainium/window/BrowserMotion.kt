package silverpoetry.rainium.window

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.nav.runtime.NavProgrammaticEasing
import top.yukonga.miuix.kmp.nav.transition.NavMotion
import top.yukonga.miuix.kmp.nav.transition.NavSettleSpec

import silverpoetry.rainium.design.menuSpring

/** A surface containing a live Android view cannot be scaled or detached mid-flight.
 * Observe progress in placement/draw only. A replacement cancels the old exit callback. */
internal class PanelMotion {
    private val fraction = Animatable(0f)
    val progress get() = fraction.value.coerceIn(0f, 1f)
    var closing by mutableStateOf(false)
        private set
    fun close() { closing = true }

    suspend fun move(open: Boolean) {
        fraction.animateTo(if (open) 1f else 0f, menuSpring(open))
    }
}

@Composable
internal fun rememberPanelMotion(ready: Boolean, dismiss: () -> Unit): PanelMotion {
    val motion = remember { PanelMotion() }
    val finish by rememberUpdatedState(dismiss)
    val closing = motion.closing
    LaunchedEffect(ready, closing) {
        motion.move(ready && !closing)
        if (closing) finish()
    }
    return motion
}

/** Shared clock for page transitions. */
internal object BrowserMotion {
    private val programmatic = NavMotion.Default.programmatic as NavSettleSpec.Tween
    val duration = programmatic.durationMillis
    // Browser overlays span the entire window. Align the last pixel without reimplementing the curve.
    private val end = NavProgrammaticEasing.transform(1f)
    val easing = Easing { NavProgrammaticEasing.transform(it) / end }
    const val dim = .5f
    fun overview(open: Boolean) = tween<Float>(if (open) 275 else 225, easing = easing)
    fun <T> step() = tween<T>(duration, easing = easing)
}

/** A route has just two states. Its content, dimmer and covered index all use
 * this single position. An interrupted exit reverses from the current pixel. */
@Stable
internal class PageMotion(initiallyVisible: Boolean) {
    private val position = Animatable(if (initiallyVisible) 1f else 0f)
    val progress get() = position.value
    val entered by derivedStateOf { position.value == 1f }

    suspend fun moveTo(visible: Boolean) {
        val target = if (visible) 1f else 0f
        if (progress == target) return
        val duration = (BrowserMotion.duration * abs(target - progress)).roundToInt().coerceAtLeast(1)
        position.animateTo(target, tween(duration, easing = BrowserMotion.easing))
    }
}

/** Initial/restored screens are already in place. Closed destinations own no animation
 * nodes. Keep an exiting screen only until its last frame, even when motion is disabled. */
@Composable
internal fun rememberPageMotion(visible: Boolean): PageMotion? {
    var retained by remember { mutableStateOf(visible) }
    if (!visible && !retained) return null
    val motion = remember { PageMotion(initiallyVisible = retained) }
    LaunchedEffect(motion, visible) {
        if (visible) retained = true
        motion.moveTo(visible)
        if (!visible) retained = false
    }
    return motion
}

@Composable
internal fun PageSlide(motion: PageMotion, visible: Boolean, modifier: Modifier = Modifier,
                       content: @Composable () -> Unit) {
    val sign = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    val hidden = !visible || !motion.entered
    Box(Modifier.fillMaxSize()) {
        // Only layer properties change on each frame. The scrim has a single opaque primitive.
        Spacer(Modifier.matchParentSize().graphicsLayer {
            val p = motion.progress
            compositingStrategy = CompositingStrategy.ModulateAlpha
            alpha = if (p < 1f) BrowserMotion.dim * p else 0f
        }.background(Color.Black))
        Box(Modifier.fillMaxSize().graphicsLayer {
            translationX = (sign * size.width * (1f - motion.progress)).roundToInt().toFloat()
        }.then(modifier).blockMovingTouches(!visible)
            .then(if (hidden) Modifier.clearAndSetSemantics {} else Modifier)) { content() }
    }
}

internal fun Modifier.blockMovingTouches(moving: Boolean): Modifier =
    if (!moving) this else pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }
