package silverpoetry.rainium.design

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.backdropTextureOrigin
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.progressiveBlur
import top.yukonga.miuix.kmp.blur.runtimeShaderEffect
import top.yukonga.miuix.kmp.material.internal.InternalGraphicsResourceApi

/** Blend the immersive webpage rail into the same sampled strip used by its controls. */
@Composable
@OptIn(InternalGraphicsResourceApi::class)
fun WebRailBackground(source: GlassSource, paper: Color, modifier: Modifier) {
    val softness = if (LocalLiquidGlass.current) LocalGlassSoftness.current else null
    Spacer(modifier.drawBackdrop(
        backdrop = source.layer,
        shape = { RectangleShape },
        effects = {
            progressiveBlur((softness?.let { 8f + glassBlurDp(it) * 1.2f } ?: 15f).dp.toPx(), gradient = WebRamp)
            val height = size.height.coerceAtLeast(1f)
            val fade = 72.dp.toPx().coerceIn(1f, height)
            val slope = downscaleFactor.coerceAtLeast(1f) / fade
            val offset = 1f - height / fade - backdropTextureOrigin.y * slope
            runtimeShaderEffect("RainiumEdgeFade", EdgeFade, "content") {
                setFloatUniform("axis", slope, offset)
                setFloatUniform("tint", paper.red, paper.green, paper.blue, .18f)
            }
        },
    ))
}

// Match the clear end to the live page, not to the rectangular rail.
// The stable sampled strip includes space for the fade and the blur kernel.
val WebRailOverhang = 32.dp
private val WebRamp = ProgressiveBlur.Top.copy(startFraction = .2f, endFraction = .94f)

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
