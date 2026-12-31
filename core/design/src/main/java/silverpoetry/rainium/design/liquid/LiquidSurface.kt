package silverpoetry.rainium.design.liquid

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.design.LocalStrongGlassBlur
import top.yukonga.miuix.kmp.blur.BackdropEffectScope
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.material.drawEdgeStroke
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs

// Keep both recorded tab layers and the browser controls on the same optical path.
// Reserve the overscan before blur so the displaced edge samples real neighbours.
internal fun BackdropEffectScope.liquidBase(strong: Boolean, popup: Boolean = false, pull: Float = 0f) {
    padding = maxOf(padding, 40.dp.toPx())
    vibrancy()
    val radius = if (popup) {
        if (strong) 24.dp else 12.dp
    } else if (strong) 12.dp else 4.dp
    blur(radius.toPx())
    val depth = minOf(24.dp.toPx(), size.minDimension / 2f)
    lens(depth, depth * (1f + .18f * pull), chromaticAberration = .2f * pull)
}

@Composable
internal fun Modifier.liquidSurface(
    backdrop: LayerBackdrop,
    shape: Shape = CircleShape,
    popup: Boolean = false,
    drag: (() -> Float)? = null,
    shadow: Boolean = true,
): Modifier {
    val strong = LocalStrongGlassBlur.current
    val scheme = MiuixTheme.colorScheme
    val dark = scheme.surface.luminance() < .5f
    val surface = if (dark) scheme.surfaceContainer else scheme.surface
    val tint = surface.copy(alpha = if (popup) .72f else .4f)
    val stroke = rememberGravityRotatedStroke(iosIndicatorSpecular, -45f)
    val elevation = if (shadow) Modifier.dropShadow(shape, Shadow(
        radius = 10.dp, color = Color.Black, alpha = if (dark) .2f else .1f,
    )) else Modifier
    val feedback = if (popup) Modifier else {
        val scope = rememberCoroutineScope()
        val highlight = remember(scope) { InteractiveHighlight(scope) }
        highlight.modifier.then(highlight.gestureModifier)
    }
    return then(elevation).drawBackdrop(
        backdrop = backdrop, shape = { shape },
        effects = { liquidBase(strong, popup, abs(drag?.invoke() ?: 0f).coerceIn(0f, 1f)) },
        onDrawSurface = { drawRect(tint) },
        onDrawFront = { drawEdgeStroke(shape, stroke.value, alpha = .75f) },
    ).then(feedback)
}
