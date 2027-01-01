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
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.progressiveBlur
import top.yukonga.miuix.kmp.blur.runtimeShaderEffect
import top.yukonga.miuix.kmp.material.internal.InternalGraphicsResourceApi

/** Reuse the current scroll layer or the existing webpage strip. Never recapture the window. */
@Composable
@OptIn(InternalGraphicsResourceApi::class)
fun LiquidEdge(source: GlassSource, paper: Color, modifier: Modifier, bottom: Boolean = false,
    webRail: Boolean = false) {
    val strong = LocalStrongGlassBlur.current
    val tint = if (webRail) .18f else .52f
    Spacer(modifier.drawBackdrop(
        backdrop = source.layer,
        shape = { RectangleShape },
        effects = {
            // A pinned header can have several rows. Keep its entire footprint
            // diffuse, then blend back into the list outside the controls. The
            // web rail instead shares the existing progressive webpage strip.
            if (webRail) progressiveBlur((if (strong) 23.dp else 15.dp).toPx(), gradient = WebRamp)
            else blur((if (strong) 21.dp else 17.dp).toPx())
            val height = size.height.coerceAtLeast(1f)
            val fade = (if (webRail) 72.dp else ScrollEdgeFade).toPx().coerceIn(1f, height)
            val slope = (if (bottom) -1f else 1f) * downscaleFactor.coerceAtLeast(1f) / fade
            val offset = (if (bottom) 1f else 1f - height / fade) - backdropTextureOrigin.y * slope
            runtimeShaderEffect("RainiumEdgeFade", EdgeFade, "content") {
                setFloatUniform("axis", slope, offset)
                setFloatUniform("tint", paper.red, paper.green, paper.blue, tint)
            }
        },
    ))
}

// Match the clear end to the live page, not to the rectangular rail.
// The stable sampled strip includes space for the fade and the blur kernel.
val WebRailOverhang = 32.dp
internal val ScrollEdgeFade = 26.dp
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
