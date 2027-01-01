// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package silverpoetry.rainium.design.liquid

// Adapted for Rainium from the Miuix example at 2a19fa6d32c4 (Apache-2.0).

// Adapted from Kyant0/AndroidLiquidGlass — https://github.com/Kyant0/AndroidLiquidGlass (Apache 2.0).

import top.yukonga.miuix.kmp.blur.backdropTextureOrigin
import top.yukonga.miuix.kmp.material.internal.InternalGraphicsResourceApi
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.fastCoerceAtMost
import top.yukonga.miuix.kmp.blur.BackdropEffectScope
import top.yukonga.miuix.kmp.blur.runtimeShaderEffect
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported

/**
 * Rounded-rect refraction lens with optional chromatic dispersion.
 *
 * @param chromaticAberration Strength of the rim chromatic dispersion. `0` disables the
 *  effect and skips the extra colour samples. Typical values: `0.1` for subtle,
 *  `0.2` for Apple-pill-like, `0.3+` for pronounced rainbow halo. The dispersion offset
 *  scales with the refraction depth so it concentrates at the rim band's outer edge.
 */
@OptIn(InternalGraphicsResourceApi::class)
internal fun BackdropEffectScope.lens(
    refractionHeight: Float,
    refractionAmount: Float,
    depthEffect: Boolean = false,
    chromaticAberration: Float = 0f,
    frostRadius: Float = 0f,
    dark: Boolean = false,
    boundedRim: Boolean = false,
) {
    if (!isRuntimeShaderSupported()) return
    if (refractionHeight <= 0f || refractionAmount <= 0f) return

    if (padding < refractionAmount) {
        padding = refractionAmount
    }

    val radii = roundedRectCornerRadii() ?: return
    // Small controls need a sharper source than the downsampled blur pyramid.
    // Reuse the recorded layer and filter only the part behind the control.
    if (frostRadius > 0f) {
        padding = maxOf(padding, refractionHeight * 1.65f + frostRadius)
        // Keep the entire bevel sampled at least once per dp, even on dense
        // screens. Blur strength must not turn a one-pixel highlight into stairs.
        downscaleFactor = (frostRadius * .28f).coerceIn(1f, 2f)
    }

    val sf = downscaleFactor.coerceAtLeast(1f)
    val scaledSizeW = size.width / sf
    val scaledSizeH = size.height / sf
    // MIUIX clips blur padding independently on each side at the window edge.
    // Use the texture's actual top-left origin, already in downscaled texels.
    val origin = backdropTextureOrigin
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
        setFloatUniform("refractionAmount", -scaledRefractionAmount)
        setFloatUniform("frost", frostRadius / sf)
        setFloatUniform("boundedRim", if (boundedRim) 1f else 0f)
        setFloatUniform("ink", if (dark) 1f else 0f)
        setFloatUniform("depthEffect", if (depthEffect) 1f else 0f)
        setFloatUniform("chromaticAberration", chromaticAberration)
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
uniform float depthEffect;
uniform float frost;
uniform float ink;
uniform float boundedRim;
uniform float chromaticAberration;

$ROUNDED_RECT_SDF

// Two rotated rings. Keep contrast in the reflection, soften type underneath
// the label. Distances are in the same texture coordinates as the normal.
half4 soft(float2 c, float r) {
    if (r <= 0.0) return content.eval(c);
    float2 x = float2(0.53, 0.0) * r;
    float2 y = x.yx;
    float2 a = float2(0.90, 0.37) * r;
    float2 b = a.yx;
    float2 m = float2(-a.x, a.y);
    float2 n = m.yx;
    return content.eval(c) * 0.16
        + (content.eval(c+x) + content.eval(c-x) + content.eval(c+y) + content.eval(c-y)) * 0.11
        + (content.eval(c+a) + content.eval(c-a) + content.eval(c+b) + content.eval(c-b)
         + content.eval(c+m) + content.eval(c-m) + content.eval(c+n) + content.eval(c-n)) * 0.05;
}

// Preserve wallpaper colour where contrast is already adequate. Lift dark
// samples under black ink (and shade bright ones under white ink) gradually.
half4 legible(half4 sampleColor, float body) {
    if (frost <= 0.0) return sampleColor;
    float luma = dot(sampleColor.rgb, half3(0.213, 0.715, 0.072)) / max(sampleColor.a, 0.001);
    float contrast = mix(luma, 1.0 - luma, ink);
    float veil = 0.42 * (1.0 - smoothstep(0.0, 0.56, contrast)) * body;
    sampleColor.rgb = mix(sampleColor.rgb, half3(sampleColor.a * (1.0 - ink)), veil);
    return sampleColor;
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 p = (coord + offset) - halfSize;
    float radius = radiusAt(p, cornerRadii);
    float inset = -sdRoundedRect(p, halfSize, radius);
    // The final shape clips at device resolution. Extend the bevel past the
    // sampling footprint so its outer texel never interpolates with raw content.
    if (inset < -1.5) return content.eval(coord);
    inset = max(0.0, inset);
    if (inset >= refractionHeight) return legible(soft(coord, frost), 1.0);

    float2 normal = gradSdRoundedRect(p, halfSize, radius);
    float2 direction = normal + depthEffect * p / max(length(p), 0.001);
    float t = 1.0 - inset / refractionHeight;
    // A sliding lens must preserve sample order at the edge. A bounded cubic
    // has a finite slope and meets the flat interior without a visible seam.
    float falloff = boundedRim > 0.5 ? smoothstep(0.0, 1.0, t) : (1.0 - sqrt(1.0 - t * t));
    float2 shift = direction * (refractionAmount * falloff
                                / max(length(direction), 0.001));
    float2 uv = coord + shift;
    half4 glass = soft(uv, frost);
    if (chromaticAberration > 0.0) {
        float2 spread = shift * (0.65 * chromaticAberration * p.x * p.y / (halfSize.x * halfSize.y));
        half4 red = content.eval(uv + spread);
        half4 blue = content.eval(uv - spread);
        glass = half4(min(half3(red.r, glass.g, blue.b), half3(glass.a)), glass.a);
    }

    if (boundedRim > 0.5) return legible(glass, smoothstep(0.0, 0.65, inset / refractionHeight));

    // The bevel sees the neighbouring page in reverse order. Measure the
    // distance from the contour itself, including on the semicircular ends.
    // Fade back into the frosted body before reaching any foreground glyphs.
    float rim = inset / (refractionHeight * 0.59);
    if (rim < 1.0) {
        float reach = inset + refractionHeight * (0.10 + rim * (2.05 - 0.64 * rim));
        float2 reflected = coord + normal * reach;
        float2 tangent = float2(normal.y, -normal.x) * (refractionHeight * 0.102);
        float2 across = normal * (refractionHeight * 0.12);
        half4 scene = content.eval(reflected) * 0.32
            + (content.eval(reflected + tangent) + content.eval(reflected - tangent)
             + content.eval(reflected + across) + content.eval(reflected - across)) * 0.17;
        float weight = 0.88 * (1.0 - smoothstep(0.33, 1.0, rim));
        glass.rgb += (scene.rgb * glass.a - glass.rgb * scene.a) * weight;
        float gleam = 0.17 * (1.0 - smoothstep(0.0, 0.26, rim));
        glass.rgb += (half3(glass.a) - glass.rgb) * gleam;
    }
    return legible(glass, smoothstep(0.10, 0.92, rim));
}
"""
