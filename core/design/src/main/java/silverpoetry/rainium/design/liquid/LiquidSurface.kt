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
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.material.drawEdgeStroke
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs

// Shared by floating controls and moving indicators. Only material density,
// ink contrast and interaction vary. Never lens an already refracted layer.
internal fun BackdropEffectScope.liquidBase(strong: Boolean, dark: Boolean, popup: Boolean = false,
    pull: Float = 0f, clear: Boolean = false) {
    val depth = minOf(13.dp.toPx(), size.minDimension * .29f)
    val displacement = depth * (1.14f + .24f * pull)
    val edgeRadius = when {
        clear -> 0.dp
        popup -> if (strong) 16.dp else 10.dp
        strong -> 6.dp
        else -> 3.5.dp
    }.toPx()
    val radius = when {
        clear -> 0.dp
        popup -> if (strong) 14.dp else 9.dp
        strong -> 4.5.dp
        else -> 2.75.dp
    }.toPx()
    val detail = when {
        clear -> 1f
        popup -> if (strong) .14f else .24f
        strong -> .44f
        else -> .64f
    }
    padding = maxOf(padding, displacement * 1.18f + edgeRadius)
    // The edge and centre sample the same texture. Keep floating controls
    // at full resolution and limit the texel pitch on larger menus.
    downscaleFactor = if (popup) minOf(1.5.dp.toPx(), 4f, radius * .28f).coerceAtLeast(1f) else 1f
    lens(depth, displacement, dark, edgeRadius, radius, detail)
}

internal const val glassRimAlpha = .52f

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
