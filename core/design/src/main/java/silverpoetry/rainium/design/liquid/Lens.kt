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

/** Sample a single filtered backdrop with a continuous outward lens. */
@OptIn(InternalGraphicsResourceApi::class)
internal fun BackdropEffectScope.lens(
    refractionHeight: Float, strength: Float, dark: Boolean, lensOnly: Boolean, popup: Boolean,
) {
    if (!isRuntimeShaderSupported() || refractionHeight <= 0f || strength <= 0f) return
    val radii = roundedRectCornerRadii() ?: return
    val sf = downscaleFactor.coerceAtLeast(1f)
    val scaledSizeW = size.width / sf
    val scaledSizeH = size.height / sf
    // MIUIX clips blur padding independently on each side at the window edge.
    // Use the texture's actual top-left origin, already in downscaled texels.
    val origin = backdropTextureOrigin
    val input = backdropInputTextureSize
    val scaledRefractionHeight = refractionHeight / sf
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
        setFloatUniform("strength", strength)
        setFloatUniform("extent", input.width.toFloat(), input.height.toFloat())
        setFloatUniform("ink", if (lensOnly) -1f else if (dark) 1f else 0f)
        setFloatUniform("density", if (popup) 2.45f else 1.53f)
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
uniform float strength;
uniform float ink;
uniform float density;
uniform float2 extent;

$ROUNDED_RECT_SDF

// Use one continuous transfer curve for both the rim and the body. Work
// with premultiplied colours so clipped samples cannot add a dark halo.
half4 legible(half4 c, float body) {
    if (ink < 0.0) return c;
    float luma = dot(c.rgb, half3(0.213, 0.715, 0.072)) / max(c.a, 0.001);
    // Compress only tones that compete with the ink. No flat grey wash over
    // black frames, no per-channel offsets, and no discontinuity at mid-grey.
    float risk = clamp(mix(1.0 - luma, luma, ink), 0.0, 1.0);
    float compression = mix(0.20, density, body) * risk;
    c.rgb = mix(c.rgb, half3(c.a * (1.0 - ink)), compression / (1.0 + compression));
    return c;
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 p = (coord + offset) - halfSize;
    float radius = radiusAt(p, cornerRadii);
    float inset = -sdRoundedRect(p, halfSize, radius);
    // Anchor the image at the physical contour. Some GPUs crop intermediate
    // filters to the destination bounds even when the input has padding.
    // Move outward by less than the available inset, with zero displacement
    // and slope at the inner join. This preserves the order of adjacent texels.
    float depth = min(refractionHeight, radius);
    float t = clamp(inset / max(depth, 0.001), 0.0, 1.0);
    float2 normal = gradSdRoundedRect(p, halfSize, radius);
    // A convex shoulder stretches a short band at the contour. Its
    // attenuation decreases monotonically from 1 to 0 with a horizontal
    // tangent at the join. The sample never folds back over a previous texel.
    float shoulder = (1.0 - t) * (1.0 - t);
    float bend = shoulder / (shoulder + 0.52 * t * t);
    float shift = strength * depth * t * bend;
    float2 uv = clamp(coord + normal * shift, float2(0.5), extent - 0.5);
    half4 glass = legible(content.eval(uv), smoothstep(0.0, 0.73, t));
    float light = 0.5 - 0.5 * dot(normal, float2(0.6, 0.8));
    float gleam = (0.045 + 0.30 * light) * (1.0 - smoothstep(0.0, 0.135, t));
    glass.rgb = mix(glass.rgb, half3(glass.a), gleam);
    return glass;
}
"""
