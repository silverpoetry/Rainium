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

/** The original outward refraction and a clearer centre share one backdrop sample. */
@OptIn(InternalGraphicsResourceApi::class)
internal fun BackdropEffectScope.lens(
    refractionHeight: Float, refractionAmount: Float, dark: Boolean,
    edgeRadius: Float, radius: Float, detail: Float,
) {
    if (!isRuntimeShaderSupported() || refractionHeight <= 0f || refractionAmount <= 0f) return
    val radii = roundedRectCornerRadii() ?: return
    val sf = downscaleFactor.coerceAtLeast(1f)
    val scaledSizeW = size.width / sf
    val scaledSizeH = size.height / sf
    // MIUIX clips blur padding independently on each side at the window edge.
    // Use the texture's actual top-left origin, already in downscaled texels.
    val origin = backdropTextureOrigin
    val input = backdropInputTextureSize
    val scaledRefractionHeight = refractionHeight / sf
    val scaledRefractionAmount = refractionAmount / sf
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
        setFloatUniform("refractionHeight", scaledRefractionHeight)
        setFloatUniform("refractionAmount", scaledRefractionAmount)
        setFloatUniform("extent", input.width.toFloat(), input.height.toFloat())
        setFloatUniform("edgeFrost", edgeRadius / sf)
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
uniform float refractionHeight;
uniform float refractionAmount;
uniform float ink;
uniform float edgeFrost;
uniform float frost;
uniform float detail;
uniform float2 extent;

$ROUNDED_RECT_SDF

// Softly compress only the end of the luminance range that would hide the
// foreground. Keep hue, and keep the original scene visible at the rim.
half4 legible(half4 c, float body, bool edge) {
    if (ink < 0.0) return c;
    float luma = dot(c.rgb, half3(0.213, 0.715, 0.072)) / max(c.a, 0.001);
    float contrast = mix(luma, 1.0 - luma, ink);
    float lift = edge
        ? (1.0 - smoothstep(0.0, 0.86, contrast)) * (0.47 - 0.18 * contrast) * body
        : 0.64 * (1.0 - 0.82 * contrast);
    c.rgb = mix(c.rgb, half3(c.a * (1.0 - ink)), lift);
    return c;
}

half4 scene(float2 q) {
    return content.eval(clamp(q, float2(0.5), extent - 0.5));
}

// The same footprint is used at every density, with a tighter aperture
// near the contour. Normalize premultiplied samples across clipped corners.
half4 edgeDiffuse(float2 q, float radius) {
    if (radius < 0.01) return scene(q);
    float2 dx = float2(radius * 0.55, 0.0);
    float2 dy = dx.yx;
    float2 a = float2(0.97, 0.40) * radius;
    float2 b = a.yx;
    float2 c = float2(-a.x, a.y);
    float2 d = c.yx;
    return scene(q) * 0.16
        + (scene(q + dx) + scene(q - dx) + scene(q + dy) + scene(q - dy)) * 0.11
        + (scene(q + a) + scene(q - a) + scene(q + b) + scene(q - b)
         + scene(q + c) + scene(q - c) + scene(q + d) + scene(q - d)) * 0.05;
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

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 p = (coord + offset) - halfSize;
    float radius = radiusAt(p, cornerRadii);
    float inset = -sdRoundedRect(p, halfSize, radius);
    if (inset >= refractionHeight) return legible(diffuse(coord, frost), 1.0, false);
    float2 normal = gradSdRoundedRect(p, halfSize, radius);
    float t = clamp(inset / refractionHeight, 0.0, 1.0);
    // Inward distance maps to d - A(1 - d/H)^2. Its derivative is
    // always >= 1, joining the body at slope 1 without a fold or step.
    float2 shift = normal * (refractionAmount * (1.0 - t) * (1.0 - t));
    float2 uv = coord + shift;
    half4 glass = edgeDiffuse(uv, edgeFrost * smoothstep(0.04, 0.90, t));
    // At a physical screen boundary, use the corresponding in-bounds colour
    // for missing channels. Never show a transparent notch or a coloured dot.
    if (glass.a < 0.999) glass += scene(coord) * (1.0 - glass.a);
    if (t < 0.5) {
        float2 spread = shift * (0.13 * (1.0 - smoothstep(0.0, 0.5, t)));
        half4 outer = scene(uv + spread);
        half4 inner = scene(uv - spread);
        glass.r += (outer.r * glass.a - glass.r * outer.a) * 0.76;
        glass.b += (inner.b * glass.a - glass.b * inner.a) * 0.76;
    }
    float light = 0.5 - 0.5 * dot(normal, float2(0.6, 0.8));
    float gleam = (0.08 + 0.30 * light) * (1.0 - smoothstep(0.0, 0.22, t));
    glass.rgb = mix(glass.rgb, half3(glass.a), gleam);
    half4 edge = legible(glass, 0.12 + 0.88 * smoothstep(0.0, 0.75, t), true);
    // The chromatic rim has ended here. Blend the filters before the
    // displacement reaches zero so the clear centre has no visible seam.
    if (t <= 0.55) return edge;
    half4 centre = legible(diffuse(uv, frost), 1.0, false);
    return mix(edge, centre, smoothstep(0.55, 1.0, t));
}
"""
