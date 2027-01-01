package silverpoetry.rainium.design.liquid

import silverpoetry.rainium.design.LocalWallpaperInk
import silverpoetry.rainium.design.LocalPageInk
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
import silverpoetry.rainium.design.LocalGlassSoftness
import silverpoetry.rainium.design.glassBlurDp
import top.yukonga.miuix.kmp.blur.BackdropEffectScope
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.material.drawEdgeStroke
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs

// Shared by floating controls and moving indicators. Only material density,
// ink contrast and interaction vary. Never lens an already refracted layer.
internal fun BackdropEffectScope.liquidBase(softness: Float, dark: Boolean, popup: Boolean = false,
    pull: Float = 0f, lensOnly: Boolean = false) {
    val press = pull.coerceIn(0f, 1f)
    val depth = minOf((15f + 2f * press).dp.toPx(), size.minDimension * (.34f + .035f * press))
    val strength = .88f + .085f * press
    val radius = glassBlurDp(softness, popup).dp.toPx()
    // Filter the source before bending it. The rim and the centre must
    // address the same texels, even when the control straddles the screen.
    padding = maxOf(padding, 1.5f * radius)
    if (radius > 0f) blur(radius)
    lens(depth, strength, dark, lensOnly, popup)
}

internal const val glassRimAlpha = .47f

internal fun glassFloatShadow(dark: Boolean) = Shadow(
    radius = 8.dp, color = Color.Black, alpha = if (dark) .16f else .075f,
)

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
    val foreground = (LocalWallpaperInk.current ?: LocalPageInk.current)?.takeUnless { popup }
    val dark = lightContent || (foreground?.let { it.luminance() > .5f } ?: (scheme.surface.luminance() < .5f))
    val stroke = rememberGravityRotatedStroke(iosIndicatorSpecular, -45f)
    val elevation = if (shadow) Modifier.dropShadow(shape, glassFloatShadow(dark)) else Modifier
    val feedback = if (popup) Modifier else {
        val scope = rememberCoroutineScope()
        val highlight = remember(scope) { InteractiveHighlight(scope) }
        highlight.modifier.then(highlight.gestureModifier)
    }
    return then(elevation).drawBackdrop(
        backdrop = backdrop, shape = { shape },
        effects = {
            liquidBase(softness, dark, popup, abs(drag?.invoke() ?: 0f))
        },
        onDrawFront = { drawEdgeStroke(shape, stroke.value, alpha = if (popup) .75f else glassRimAlpha) },
    ).then(feedback)
}
