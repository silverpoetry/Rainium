package silverpoetry.rainium.design.liquid

import silverpoetry.rainium.design.LocalWallpaperInk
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.design.LocalStrongGlassBlur
import top.yukonga.miuix.kmp.blur.BackdropEffectScope
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.material.drawEdgeStroke
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs

// A rail and its indicator always sample the page directly.
// Reserve the overscan before blur so the displaced edge samples real neighbours.
internal fun BackdropEffectScope.liquidBase(strong: Boolean, dark: Boolean, popup: Boolean = false, pull: Float = 0f,
    clear: Boolean = false) {
    // Keep a quiet centre for glyphs and address text. The moving thumb has its own lens.
    val depth = if (popup) minOf(24.dp.toPx(), size.minDimension / 2f)
        else minOf(14.dp.toPx(), size.minDimension * .28f)
    val displacement = depth * (if (popup) 1f else .8f + .18f * pull)
    if (popup) {
        val radius = if (strong) 24.dp else 12.dp
        padding = maxOf(padding, displacement + radius.toPx())
        vibrancy()
        blur(radius.toPx())
        lens(depth, displacement)
    } else if (clear) {
        // The home backdrop contains only wallpaper. Refract the edge at native
        // resolution and read the centre once, without the frosted kernel.
        padding = maxOf(padding, depth * 1.65f)
        lens(depth, displacement, chromaticAberration = .2f * pull)
    } else {
        // On text-rich surfaces a reflected outer strip reproduces inverted
        // glyphs. Keep the bevel inside the contour, with a monotonic warp.
        val bevel = minOf(depth, 7.dp.toPx())
        lens(bevel, bevel * (.44f + .1f * pull), chromaticAberration = .14f * pull,
            frostRadius = (if (strong) 5.2.dp else 2.6.dp).toPx(), dark = dark, boundedRim = true)
    }
}

@Composable
internal fun Modifier.liquidSurface(
    backdrop: LayerBackdrop,
    shape: Shape = CircleShape,
    popup: Boolean = false,
    drag: (() -> Float)? = null,
    shadow: Boolean = true,
    headerBlur: Dp? = null,
): Modifier {
    val clear = headerBlur == null && !popup && LocalWallpaperInk.current != null
    val strong = LocalStrongGlassBlur.current
    val scheme = MiuixTheme.colorScheme
    val dark = scheme.surface.luminance() < .5f
    val surface = if (dark) scheme.surfaceContainer else scheme.surface
    val tint = surface.copy(alpha = when {
        popup -> .72f
        headerBlur != null -> .36f
        strong -> .19f
        else -> .11f
    })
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
        effects = {
            if (headerBlur != null) {
                // A scrolling icon can align exactly with a fixed one. Use the
                // header's blur once, then bend only the rim of that result.
                val rim = minOf(7.dp.toPx(), size.minDimension * .28f)
                padding = maxOf(padding, headerBlur.toPx() + rim * 1.65f)
                blur(headerBlur.toPx())
                lens(rim, rim * .44f, boundedRim = true)
            } else {
                liquidBase(strong, dark, popup, abs(drag?.invoke() ?: 0f).coerceIn(0f, 1f), clear)
            }
        },
        onDrawSurface = { if (!clear) drawRect(tint) },
        onDrawFront = { drawEdgeStroke(shape, stroke.value, alpha = if (popup) .75f else .52f) },
    ).then(feedback)
}
