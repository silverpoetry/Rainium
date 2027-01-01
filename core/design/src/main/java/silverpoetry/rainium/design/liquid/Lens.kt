// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package silverpoetry.rainium.design.liquid

// Adapted for Rainium from the Miuix example at 2a19fa6d32c4 (Apache-2.0).

// Adapted from Kyant0/AndroidLiquidGlass — https://github.com/Kyant0/AndroidLiquidGlass (Apache 2.0).

import top.yukonga.miuix.kmp.blur.backdropTextureOrigin
import top.yukonga.miuix.kmp.blur.backdropInputTextureSize
import top.yukonga.miuix.kmp.material.internal.InternalGraphicsResourceApi
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.fastCoerceAtMost
import top.yukonga.miuix.kmp.blur.BackdropEffectScope
import top.yukonga.miuix.kmp.blur.runtimeShaderEffect
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported

/** Samples a narrow optical bevel and the clear centre in the same pass. */
@OptIn(InternalGraphicsResourceApi::class)
internal fun BackdropEffectScope.lens(
    bevelWidth: Float, compression: Float, dark: Boolean, radius: Float, detail: Float,
) {
    if (!isRuntimeShaderSupported() || bevelWidth <= 0f || compression <= 0f) return
    val radii = roundedRectCornerRadii() ?: return
    val sf = downscaleFactor.coerceAtLeast(1f)
    val scaledSizeW = size.width / sf
    val scaledSizeH = size.height / sf
    // MIUIX clips blur padding independently on each side at the window edge.
    // Use the texture's actual top-left origin, already in downscaled texels.
    val origin = backdropTextureOrigin
    val input = backdropInputTextureSize
    val scaledBevelWidth = bevelWidth / sf
    for (i in radii.indices) {
        radii[i] /= sf
    }

    runtimeShaderEffect(
        key = "RainiumLiquidLens",
        shaderString = ROUNDED_RECT_REFRACTION_SHADER,
        uniformShaderName = "content",
    ) {
        setFloatUniform("size", scaledSizeW, scaledSizeH)
        setFloatUniform("offset", -origin.x, -origin.y)
        setFloatUniform("cornerRadii", radii)
        setFloatUniform("bevelWidth", scaledBevelWidth)
        setFloatUniform("compression", compression)
        setFloatUniform("extent", input.width.toFloat(), input.height.toFloat())
        setFloatUniform("frost", radius / sf)
        setFloatUniform("detail", detail)
        setFloatUniform("ink", if (radius <= 0f) -1f else if (dark) 1f else 0f)
    }
}

private fun BackdropEffectScope.roundedRectCornerRadii(): FloatArray? {
    val cornerShape = shape as? CornerBasedShape ?: return null
    val sizePx = size
    val maxRadius = sizePx.minDimension / 2f
    val isLtr = layoutDirection == LayoutDirection.Ltr
    val topLeft = if (isLtr) cornerShape.topStart.toPx(sizePx, this) else cornerShape.topEnd.toPx(sizePx, this)
    val topRight = if (isLtr) cornerShape.topEnd.toPx(sizePx, this) else cornerShape.topStart.toPx(sizePx, this)
    val bottomRight = if (isLtr) cornerShape.bottomEnd.toPx(sizePx, this) else cornerShape.bottomStart.toPx(sizePx, this)
    val bottomLeft = if (isLtr) cornerShape.bottomStart.toPx(sizePx, this) else cornerShape.bottomEnd.toPx(sizePx, this)
    return floatArrayOf(
        topLeft.fastCoerceAtMost(maxRadius),
        topRight.fastCoerceAtMost(maxRadius),
        bottomRight.fastCoerceAtMost(maxRadius),
        bottomLeft.fastCoerceAtMost(maxRadius),
    )
}

private const val ROUNDED_RECT_SDF = """
float radiusAt(float2 coord, float4 radii) {
    if (coord.x >= 0.0) {
        if (coord.y <= 0.0) return radii.y;
        else return radii.z;
    } else {
        if (coord.y <= 0.0) return radii.x;
        else return radii.w;
    }
}

float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    float outside = length(max(cornerCoord, 0.0)) - radius;
    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
    return outside + inside;
}

float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    if (cornerCoord.x > 0.0 || cornerCoord.y > 0.0) {
        return sign(coord) * normalize(max(cornerCoord, 0.0));
    } else {
        float gradX = step(cornerCoord.y, cornerCoord.x);
        return sign(coord) * float2(gradX, 1.0 - gradX);
    }
}
"""

private const val ROUNDED_RECT_REFRACTION_SHADER = """
uniform shader content;

uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float bevelWidth;
uniform float compression;
uniform float ink;
uniform float frost;
uniform float detail;
uniform float2 extent;

$ROUNDED_RECT_SDF

// Softly compress only the end of the luminance range that would hide the
// foreground. Keep hue, and keep the original scene visible at the rim.
half4 legible(half4 c, float body) {
    if (ink < 0.0) return c;
    float luma = dot(c.rgb, half3(0.213, 0.715, 0.072)) / max(c.a, 0.001);
    float contrast = mix(luma, 1.0 - luma, ink);
    // A continuous tone curve keeps the source colours ordered even when
    // dark text and a bright page pass beneath the same control.
    float lift = (0.50 + 0.14 * body) * (1.0 - 0.82 * contrast);
    c.rgb = mix(c.rgb, half3(c.a * (1.0 - ink)), lift);
    return c;
}

half4 scene(float2 q) {
    return content.eval(clamp(q, float2(0.5), extent - 0.5));
}

// Keep a direct sample in the centre of the filter. With only a wide
// kernel, a line of type behind the pill turns into several dark bands.
half4 diffuse(float2 q, float radius) {
    half4 sharp = scene(q);
    if (radius < 0.01) return sharp;
    float2 dx = float2(radius * 0.50, 0.0);
    float2 dy = dx.yx;
    float2 d = float2(0.65, 0.65) * radius;
    float2 e = float2(-d.x, d.y);
    half4 soft = sharp * 0.24
        + (scene(q + dx) + scene(q - dx) + scene(q + dy) + scene(q - dy)) * 0.13
        + (scene(q + d) + scene(q - d) + scene(q + e) + scene(q - e)) * 0.06;
    return mix(soft, sharp, detail);
}

// The inset maps to width * (t + compression * inwardOffset(t)).
// Its derivative is 1 - compression * (1 - t^5), always positive
// and 1 at the flat centre. Lines stay in order as the bevel magnifies them.
float inwardOffset(float t) {
    float t2 = t * t;
    float t6 = t2 * t2 * t2;
    return (5.0 + t6) / 6.0 - t;
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 p = (coord + offset) - halfSize;
    float radius = radiusAt(p, cornerRadii);
    float inset = -sdRoundedRect(p, halfSize, radius);
    // Sample within the rounded part of tight corners as well as capsules.
    float width = min(bevelWidth, max(radius, 1.0));
    if (inset >= width) return legible(diffuse(coord, frost), 1.0);
    float2 normal = gradSdRoundedRect(p, halfSize, radius);
    float t = clamp(inset / width, 0.0, 1.0);
    float2 uv = coord - normal * (width * compression * inwardOffset(t));
    half4 glass = diffuse(uv, frost * smoothstep(0.04, 0.65, t));
    // At a physical screen boundary, use the corresponding in-bounds colour
    // for missing channels. Never show a transparent notch or a coloured dot.
    if (glass.a < 0.999) glass += scene(coord) * (1.0 - glass.a);
    float light = 0.5 - 0.5 * dot(normal, float2(0.6, 0.8));
    float rim = t * 1.25;
    float keyline = 1.0 - smoothstep(0.02, 0.14, rim);
    float highlight = smoothstep(0.015, 0.09, rim) * (1.0 - smoothstep(0.15, 0.30, rim));
    half4 result = legible(glass, smoothstep(0.0, 0.65, t));
    // The thin inner highlight carries colour from the same raw scene.
    // Two tangent taps soften it without extending the warp into the centre.
    if (highlight > 0.0) {
        float2 tangent = float2(-normal.y, normal.x) * (width * 0.21);
        float2 reflectedAt = coord - normal * (width * (1.48 - 0.40 * t));
        half4 nearby = (scene(reflectedAt - tangent) + scene(reflectedAt + tangent)) * 0.5;
        half4 rimColor = legible(nearby + glass * (1.0 - nearby.a), 0.3);
        half3 rimRgb = rimColor.rgb * (result.a / max(rimColor.a, 0.001));
        result.rgb = mix(result.rgb, rimRgb, highlight * (0.23 + 0.43 * light));
    }
    result.rgb *= 1.0 - (0.075 + 0.07 * (1.0 - light)) * keyline;
    result.rgb = mix(result.rgb, half3(glass.a), highlight * (0.02 + 0.15 * light * light));
    return result;
}
"""
