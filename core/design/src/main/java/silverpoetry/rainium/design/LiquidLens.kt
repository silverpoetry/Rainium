@file:OptIn(top.yukonga.miuix.kmp.material.internal.InternalGraphicsResourceApi::class)

package silverpoetry.rainium.design

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import top.yukonga.miuix.kmp.blur.backdropInputTextureSize
import top.yukonga.miuix.kmp.blur.backdropTextureOrigin
import top.yukonga.miuix.kmp.blur.blurWithFullBackdrop
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.runtimeShaderEffect

// Distance to a physical capsule, in backdrop pixels. Displace only the sampled
// page. The moving caustic and curved end caps share the same signed drag.
private const val Lens = """
uniform shader scene;
uniform float2 extent;
uniform float2 pad;
uniform float2 last;
uniform float drive;
uniform float4 wash;

half4 main(float2 coord) {
    float2 p = coord - pad - extent * 0.5;
    float r = max(1.0, min(extent.x, extent.y) * 0.5);
    float axis = max(0.0, extent.x * 0.5 - r);
    float2 q = p - float2(clamp(p.x, -axis, axis), 0.0);
    float qLen = length(q);
    float2 normal = q / max(0.001, qLen);
    float depth = clamp(1.0 - qLen / r, 0.0, 1.0);
    float bevel = 1.0 - smoothstep(0.0, 0.55, depth);
    float strength = abs(drive);
    float u = p.x / r - drive * (axis / r + 0.35);
    float pulse = strength / (1.0 + u * u);
    float2 ray = normal * (0.25 + 0.31 * strength + 0.14 * normal.x * drive) * bevel;
    ray += float2(0.34 * drive + 0.47 * pulse * u, p.y / r * pulse * 0.42);
    float2 lookup = clamp(coord - ray * r, float2(0.5), last);
    float3 c = float3(scene.eval(lookup).rgb);
    c = mix(c, wash.rgb, wash.a * (1.0 - 0.48 * bevel - 0.28 * pulse));
    float light = dot(normal, float2(drive * 0.72 - 0.32, -0.78));
    float specular = (1.0 - smoothstep(0.0, 0.038, depth)) * (0.31 + 0.48 * abs(light));
    c += (0.08 * light - 0.045 + 0.12 * pulse) * bevel;
    c = mix(c, float3(1.0), specular + pulse * 0.08);
    return half4(half3(clamp(c, 0.0, 1.0)), 1.0);
}
"""

/** Read motion at draw time so a pointer update never remeasures the toolbar.
 * Keep the padded texture origin, especially at screen edges and in split windows. */
internal fun Modifier.liquidLens(source: GlassSource, color: Color, drag: () -> Float): Modifier =
    drawBackdrop(backdrop = source.layer, shape = { CircleShape }, effects = {
        val travel = drag().coerceIn(-1f, 1f)
        blurWithFullBackdrop(3.2f * density)
        val origin = backdropTextureOrigin
        val texture = backdropInputTextureSize
        // The input texture is downsampled by the blur pass. Its origin is
        // already in texels, while layout bounds are still in physical pixels.
        val width = size.width / downscaleFactor
        val height = size.height / downscaleFactor
        runtimeShaderEffect("RainiumNavigationLens", Lens, "scene") {
            setFloatUniform("extent", width, height)
            setFloatUniform("pad", origin.x, origin.y)
            setFloatUniform("last", texture.width - .5f, texture.height - .5f)
            setFloatUniform("drive", travel)
            setFloatUniform("wash", color.red, color.green, color.blue,
                if (color.luminance() < .179f) .56f else .49f)
        }
    })
