package silverpoetry.rainium.design.liquid

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.design.LocalGlassSoftness
import silverpoetry.rainium.design.glassBlurDp
import top.yukonga.miuix.kmp.blur.BackdropEffectScope
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs

private val DarkGlassSurface = Color(0xFF121212)
private val LightGlassSurface = Color(0xFFFAFAFA)

internal fun liquidSurfaceTint(dark: Boolean, popup: Boolean = false): Color {
    val alpha = if (popup) 0.78f else 0.63f
    return (if (dark) DarkGlassSurface else LightGlassSurface).copy(alpha = alpha)
}

// Shared by floating bars, search capsules, menus and buttons.
internal fun BackdropEffectScope.liquidBase(
    softness: Float,
    popup: Boolean = false,
    pull: Float = 0f,
    lensOnly: Boolean = false,
) {
    val press = pull.coerceIn(0f, 1f)
    val radius = glassBlurDp(softness, popup).dp.toPx()
    if (!lensOnly) vibrancy()
    padding = maxOf(padding, 1.5f * radius)
    if (radius > 0f) blur(radius)
    val heightPx = (16f + 2f * press).dp.toPx()
    val amountPx = (32f + 4f * press).dp.toPx()
    lens(refractionHeight = heightPx, refractionAmount = amountPx)
}

@Composable
internal fun Modifier.liquidSurface(
    backdrop: LayerBackdrop,
    shape: Shape = CircleShape,
    popup: Boolean = false,
    drag: (() -> Float)? = null,
    shadow: Boolean = true,
    lightContent: Boolean = false,
): Modifier {
    val softness = LocalGlassSoftness.current
    val scheme = MiuixTheme.colorScheme
    val dark = lightContent || (scheme.surface.luminance() < .5f)
    val tint = liquidSurfaceTint(dark, popup)
    val elevation = if (shadow) Modifier.outerShadow(shape) else Modifier
    val feedback = if (popup) Modifier else {
        val scope = rememberCoroutineScope()
        val pressSpot = remember(scope) { InteractiveHighlight(scope) }
        pressSpot.modifier.then(pressSpot.gestureModifier)
    }
    return then(elevation)
        .drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                liquidBase(softness, popup = popup, pull = abs(drag?.invoke() ?: 0f))
            },
            onDrawSurface = { drawRect(tint) },
        )
        .highlight(shape)
        .then(feedback)
}
