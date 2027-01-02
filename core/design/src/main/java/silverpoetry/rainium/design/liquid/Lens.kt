// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package silverpoetry.rainium.design.liquid

// Adapted for Rainium from the Miuix example at 2a19fa6d32c4 (Apache-2.0).
// Adapted from Kyant0/AndroidLiquidGlass — https://github.com/Kyant0/AndroidLiquidGlass (Apache 2.0).

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.fastCoerceAtMost
import top.yukonga.miuix.kmp.blur.BackdropEffectScope
import top.yukonga.miuix.kmp.blur.backdropInputTextureSize
import top.yukonga.miuix.kmp.blur.backdropTextureOrigin
import top.yukonga.miuix.kmp.blur.runtimeShaderEffect
import top.yukonga.miuix.kmp.material.internal.InternalGraphicsResourceApi
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported

/**
 * Convex rounded-rectangle SDF lens with a flat undistorted center (`-sd >= refractionHeight`),
 * smooth circular rim curvature (`circleMap`), `1.5x` smooth corner normal blending, and
 * optional 7-tap corner-weighted spectral dispersion for lifted interactive lenses.
 */
@OptIn(InternalGraphicsResourceApi::class)
internal fun BackdropEffectScope.lens(
    refractionHeight: Float,
    refractionAmount: Float,
    depthEffect: Float = 0f,
    chromaticAberration: Float = 0f,
) {
    if (!isRuntimeShaderSupported() || refractionHeight <= 0f || refractionAmount <= 0f) return
    val radii = roundedRectCornerRadii() ?: return
    val sf = downscaleFactor.coerceAtLeast(1f)
    val scaledSizeW = size.width / sf
    val scaledSizeH = size.height / sf
    val halfMin = minOf(scaledSizeW, scaledSizeH) * 0.5f
    if (halfMin <= 0f) return

    val origin = backdropTextureOrigin
    val input = backdropInputTextureSize
    val rawHeight = refractionHeight / sf
    val clampedHeight = minOf(rawHeight, halfMin)
    val heightRatio = if (rawHeight > 0f) clampedHeight / rawHeight else 1f
    val inwardAmount = -(refractionAmount / sf) * heightRatio
    for (i in radii.indices) {
        radii[i] /= sf
    }

    val dispersed = chromaticAberration > 0f
    runtimeShaderEffect(
        key = if (dispersed) "RainiumLiquidLensChromatic" else "RainiumLiquidLens",
        shaderString = if (dispersed) ROUNDED_RECT_CHROMATIC_LENS_SHADER else ROUNDED_RECT_LENS_SHADER,
        uniformShaderName = "content",
    ) {
        setFloatUniform("size", scaledSizeW, scaledSizeH)
        setFloatUniform("offset", -origin.x, -origin.y)
        setFloatUniform("cornerRadii", radii)
        setFloatUniform("refractionHeight", clampedHeight)
        setFloatUniform("refractionAmount", inwardAmount)
        setFloatUniform("depthEffect", depthEffect)
        setFloatUniform("extent", input.width.toFloat(), input.height.toFloat())
        if (dispersed) {
            setFloatUniform("chromaticAberration", chromaticAberration)
        }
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

private const val ROUNDED_RECT_SDF_COMMON = """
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
    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
        return sign(coord) * normalize(max(cornerCoord, 0.0));
    } else {
        float gradX = step(cornerCoord.y, cornerCoord.x);
        return sign(coord) * float2(gradX, 1.0 - gradX);
    }
}

float circleMap(float x) {
    // Cap outermost sub-pixel slope to prevent 1px contour stair-stepping on sharp text edges.
    float clamped = clamp(x, 0.0, 1.0) * 0.992;
    return 1.0 - sqrt(max(1.0 - clamped * clamped, 0.0));
}

float2 safeClamp(float2 uv, float2 extent) {
    return clamp(uv, float2(0.5), max(extent - float2(0.5), float2(0.5)));
}
"""

private const val ROUNDED_RECT_LENS_SHADER = """
uniform shader content;

uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;
uniform float2 extent;

$ROUNDED_RECT_SDF_COMMON

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);

    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= refractionHeight) {
        return content.eval(safeClamp(coord, extent));
    }
    sd = min(sd, 0.0);

    float d = circleMap(1.0 - -sd / refractionHeight) * refractionAmount;
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 radial = dot(centeredCoord, centeredCoord) > 0.0001 ? normalize(centeredCoord) : float2(0.0);
    float2 grad = normalize(gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * radial);

    float2 refractedCoord = safeClamp(coord + d * grad, extent);
    return content.eval(refractedCoord);
}
"""

private const val ROUNDED_RECT_CHROMATIC_LENS_SHADER = """
uniform shader content;

uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;
uniform float chromaticAberration;
uniform float2 extent;

$ROUNDED_RECT_SDF_COMMON

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);

    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= refractionHeight) {
        return content.eval(safeClamp(coord, extent));
    }
    sd = min(sd, 0.0);

    float d = circleMap(1.0 - -sd / refractionHeight) * refractionAmount;
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 radial = dot(centeredCoord, centeredCoord) > 0.0001 ? normalize(centeredCoord) : float2(0.0);
    float2 grad = normalize(gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * radial);

    float2 refractedCoord = coord + d * grad;
    float denom = max(halfSize.x * halfSize.y, 1.0);
    float dispersionIntensity = chromaticAberration * ((centeredCoord.x * centeredCoord.y) / denom);
    float2 dispersedCoord = d * grad * dispersionIntensity;

    half4 color = half4(0.0);

    half4 red = content.eval(safeClamp(refractedCoord + dispersedCoord, extent));
    color.r += red.r / 3.5;
    color.a += red.a / 7.0;

    half4 orange = content.eval(safeClamp(refractedCoord + dispersedCoord * (2.0 / 3.0), extent));
    color.r += orange.r / 3.5;
    color.g += orange.g / 7.0;
    color.a += orange.a / 7.0;

    half4 yellow = content.eval(safeClamp(refractedCoord + dispersedCoord * (1.0 / 3.0), extent));
    color.r += yellow.r / 3.5;
    color.g += yellow.g / 3.5;
    color.a += yellow.a / 7.0;

    half4 green = content.eval(safeClamp(refractedCoord, extent));
    color.g += green.g / 3.5;
    color.a += green.a / 7.0;

    half4 cyan = content.eval(safeClamp(refractedCoord - dispersedCoord * (1.0 / 3.0), extent));
    color.g += cyan.g / 3.5;
    color.b += cyan.b / 3.0;
    color.a += cyan.a / 7.0;

    half4 blue = content.eval(safeClamp(refractedCoord - dispersedCoord * (2.0 / 3.0), extent));
    color.b += blue.b / 3.0;
    color.a += blue.a / 7.0;

    half4 purple = content.eval(safeClamp(refractedCoord - dispersedCoord, extent));
    color.r += purple.r / 7.0;
    color.b += purple.b / 3.0;
    color.a += purple.a / 7.0;

    return color;
}
"""
