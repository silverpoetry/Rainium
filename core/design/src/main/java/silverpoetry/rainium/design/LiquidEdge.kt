package silverpoetry.rainium.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.backdropTextureOrigin
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.progressiveBlur
import top.yukonga.miuix.kmp.blur.runtimeShaderEffect
import top.yukonga.miuix.kmp.material.internal.InternalGraphicsResourceApi

/** Reuse the current scroll layer or the existing webpage strip. Never recapture the window. */
@Composable
@OptIn(InternalGraphicsResourceApi::class)
fun LiquidEdge(source: GlassSource, paper: Color, modifier: Modifier, bottom: Boolean = false,
    webRail: Boolean = false, fadeLength: Dp = if (webRail) 24.dp else if (bottom) 74.dp else 48.dp) {
    val strong = LocalStrongGlassBlur.current
    val gradient = if (bottom) BottomRamp else TopRamp
    val tint = if (webRail) .1f else if (bottom) .2f else .32f
    Spacer(modifier.drawBackdrop(
        backdrop = source.layer,
        shape = { RectangleShape },
        effects = {
            // One downscaled variable-radius blur, followed by a single tap for tint and coverage.
            // Account for asymmetric clipping at the physical window edge.
            progressiveBlur((if (strong) 23.dp else 15.dp).toPx(), gradient = gradient)
            // The fade length is independent of status and gesture insets. Keep full
            // coverage behind the title, even on a display with a large cutout.
            val height = size.height.coerceAtLeast(1f)
            val fade = fadeLength.toPx().coerceIn(1f, height)
            val slope = (if (bottom) -1f else 1f) * downscaleFactor.coerceAtLeast(1f) / fade
            val offset = (if (bottom) 1f else 1f - height / fade) - backdropTextureOrigin.y * slope
            runtimeShaderEffect("RainiumEdgeFade", EdgeFade, "content") {
                setFloatUniform("axis", slope, offset)
                setFloatUniform("tint", paper.red, paper.green, paper.blue, tint)
            }
        },
    ))
}

private val TopRamp = ProgressiveBlur.Top.copy(startFraction = .44f)
private val BottomRamp = ProgressiveBlur.Bottom.copy(startFraction = .28f)

// Premultiplied output. Both ends of the fade meet the underlying surface with zero slope.
private const val EdgeFade = """
    uniform shader content;
    uniform float2 axis;
    uniform float4 tint;

    half4 main(float2 p) {
        float d = p.y * axis.x + axis.y;
        float coverage = 1.0 - smoothstep(0.0, 1.0, d);
        half4 sampleColor = content.eval(p);
        return half4(mix(sampleColor.rgb, tint.rgb * sampleColor.a, tint.a), sampleColor.a) * coverage;
    }
"""

/** Extend the effect beneath the title without moving the first row or expanding the touch area. */
@Composable
internal fun LiquidHeader(source: GlassSource?, paper: Color, scrolled: Boolean, content: @Composable () -> Unit) {
    if (source == null) {
        content()
        return
    }
    val opacity = animateFloatAsState(if (scrolled) 1f else 0f, tween(170), label = "header fade")
    val visible by remember(opacity) { derivedStateOf { opacity.value > 0f } }
    Box {
        if (visible) {
            LiquidEdge(source, paper, Modifier.matchParentSize().layout { measurable, constraints ->
                val height = constraints.maxHeight
                val width = constraints.maxWidth
                val band = measurable.measure(Constraints.fixed(width, height + 30.dp.roundToPx()))
                layout(width, height) { band.place(0, 0) }
            }.graphicsLayer { alpha = opacity.value })
        }
        content()
    }
}
