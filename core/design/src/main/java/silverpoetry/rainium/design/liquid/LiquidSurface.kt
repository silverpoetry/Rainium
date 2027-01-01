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
import silverpoetry.rainium.design.LocalStrongGlassBlur
import top.yukonga.miuix.kmp.blur.BackdropEffectScope
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.material.drawEdgeStroke
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs

// Shared by floating controls and moving indicators. Only material density,
// ink contrast and interaction vary. Never lens an already refracted layer.
internal fun BackdropEffectScope.liquidBase(strong: Boolean, dark: Boolean, popup: Boolean = false,
    pull: Float = 0f, clear: Boolean = false) {
    val depth = minOf(13.dp.toPx(), size.minDimension * .29f)
    val strength = .76f + .18f * pull.coerceIn(0f, 1f)
    val radius = when {
        clear -> 0.dp
        popup -> if (strong) 14.dp else 9.dp
        strong -> 3.8.dp
        else -> 1.8.dp
    }.toPx()
    // Filter the source before bending it. The rim and the centre must
    // address the same texels, even when the control straddles the screen.
    padding = maxOf(padding, 1.5f * radius)
    if (radius > 0f) blur(radius)
    lens(depth, strength, dark, clear)
}

internal const val glassRimAlpha = .36f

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
    val clear = !lightContent && !popup && LocalWallpaperInk.current != null
    val strong = LocalStrongGlassBlur.current
    val scheme = MiuixTheme.colorScheme
    val foreground = LocalPageInk.current?.takeUnless { popup }
    val dark = lightContent || (foreground?.let { it.luminance() > .5f } ?: (scheme.surface.luminance() < .5f))
    // Preserve the colour of the underlying material. A dense menu can need
    // extra separation. A floating tool should not carry a fixed pale wash.
    val tint = when {
        popup && lightContent -> scheme.surface.copy(alpha = .56f)
        popup -> (if (dark) scheme.surfaceContainer else scheme.surface).copy(alpha = .69f)
        lightContent -> Color(0xFF303136).copy(alpha = .14f)
        else -> Color.Transparent
    }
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
            liquidBase(strong, dark, popup, abs(drag?.invoke() ?: 0f).coerceIn(0f, 1f), clear)
        },
        onDrawSurface = { if (tint.alpha > 0f) drawRect(tint) },
        onDrawFront = { drawEdgeStroke(shape, stroke.value, alpha = if (popup) .75f else glassRimAlpha) },
    ).then(feedback)
}
