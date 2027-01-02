// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package silverpoetry.rainium.design.liquid

// Adapted from Kyant0/AndroidLiquidGlass — https://github.com/Kyant0/AndroidLiquidGlass (Apache 2.0).

import android.graphics.BlurMaskFilter
import android.graphics.RuntimeShader as PlatformRuntimeShader
import android.os.Build
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativePaint
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceAtMost
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import kotlin.math.PI
import kotlin.math.ceil

@Immutable
internal data class Highlight(
    val width: Dp = 0.5.dp,
    val blurRadius: Dp = 0.25.dp,
    val alpha: Float = 1f,
    val color: Color = Color.White.copy(alpha = 0.50f),
    val angleRad: Float = (PI / 4.0).toFloat(),
    val falloff: Float = 1f,
    val blendMode: BlendMode = BlendMode.Plus,
) {
    companion object {
        @Stable
        val Default: Highlight = Highlight()
    }
}

internal fun Modifier.highlight(
    shape: Shape,
    highlight: () -> Highlight? = { Highlight.Default },
): Modifier = this then HighlightElement(shape, highlight)

private class HighlightElement(
    val shape: Shape,
    val highlight: () -> Highlight?,
) : ModifierNodeElement<HighlightNode>() {

    override fun create(): HighlightNode = HighlightNode(shape, highlight)

    override fun update(node: HighlightNode) {
        node.shape = shape
        node.highlight = highlight
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "highlight"
        properties["shape"] = shape
        properties["highlight"] = highlight
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is HighlightElement) return false
        return shape == other.shape && highlight == other.highlight
    }

    override fun hashCode(): Int = 31 * shape.hashCode() + highlight.hashCode()
}

private class HighlightNode(
    var shape: Shape,
    var highlight: () -> Highlight?,
) : Modifier.Node(),
    DrawModifierNode {

    override val shouldAutoInvalidate: Boolean = false

    private var highlightLayer: GraphicsLayer? = null
    private val paint = Paint().apply { style = PaintingStyle.Stroke }
    private var clipPath: Path? = null
    private var runtimeShader: Any? = null
    private var prevBlurPx = Float.NaN
    private var recordedShape: Shape? = null
    private var recordedSize: Size = Size.Unspecified
    private var recordedDirection: LayoutDirection? = null
    private var recordedWidthPx = Float.NaN
    private var recordedBlurPx = Float.NaN
    private var recordedColor: Color = Color.Unspecified
    private var recordedAngle = Float.NaN
    private var recordedFalloff = Float.NaN

    override fun ContentDrawScope.draw() {
        drawContent()

        val current = highlight() ?: return
        if (current.alpha <= 0f || current.width <= 0.dp || size.minDimension <= 0f) return
        val layer = highlightLayer ?: return

        val clampedHalf = current.width.toPx().coerceAtMost(size.minDimension / 2f)
        val strokeWidthPx = ceil(clampedHalf) * 2f
        val blurPx = current.blurRadius.toPx().coerceAtLeast(0f)

        if (
            recordedShape != shape ||
            recordedSize != size ||
            recordedDirection != layoutDirection ||
            recordedWidthPx != strokeWidthPx ||
            recordedBlurPx != blurPx ||
            recordedColor != current.color ||
            recordedAngle != current.angleRad ||
            recordedFalloff != current.falloff
        ) {
            val outline = shape.createOutline(size, layoutDirection, this)
            paint.strokeWidth = strokeWidthPx
            paint.color = current.color
            if (prevBlurPx != blurPx) {
                paint.nativePaint.maskFilter =
                    if (blurPx > 0f) BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL) else null
                prevBlurPx = blurPx
            }
            if (Build.VERSION.SDK_INT >= 33 && isRuntimeShaderSupported()) {
                val shader = (runtimeShader as? PlatformRuntimeShader)
                    ?: PlatformRuntimeShader(AMBIENT_HIGHLIGHT_SHADER).also { runtimeShader = it }
                val radii = shapeCornerRadii(shape, size, layoutDirection, this)
                shader.setFloatUniform("size", size.width, size.height)
                shader.setFloatUniform("cornerRadii", radii)
                shader.setColorUniform("color", current.color.toArgb())
                shader.setFloatUniform("angle", current.angleRad)
                shader.setFloatUniform("falloff", current.falloff)
                // Keep Paint alpha at 1.0 when a color-carrying RuntimeShader is active,
                // otherwise Skia multiplies current.color.alpha a second time.
                paint.color = Color.White
                paint.shader = shader
            } else {
                paint.shader = null
                paint.color = current.color
            }

            val path = when (outline) {
                is Outline.Rectangle -> null
                is Outline.Rounded -> (clipPath ?: Path().also { clipPath = it }).apply {
                    reset()
                    addRoundRect(outline.roundRect)
                }
                is Outline.Generic -> outline.path
            }
            val layerSize = IntSize(
                width = ceil(size.width).toInt() + 2,
                height = ceil(size.height).toInt() + 2,
            )
            layer.record(size = layerSize) {
                drawContext.transform.translate(1f, 1f)
                try {
                    val canvas = drawContext.canvas
                    canvas.save()
                    if (outline is Outline.Rectangle) {
                        canvas.clipRect(outline.rect)
                    } else if (path != null) {
                        canvas.clipPath(path)
                    }
                    canvas.drawOutline(outline, paint)
                    canvas.restore()
                } finally {
                    drawContext.transform.translate(-1f, -1f)
                }
            }
            recordedShape = shape
            recordedSize = size
            recordedDirection = layoutDirection
            recordedWidthPx = strokeWidthPx
            recordedBlurPx = blurPx
            recordedColor = current.color
            recordedAngle = current.angleRad
            recordedFalloff = current.falloff
        }

        layer.alpha = current.alpha
        layer.blendMode = current.blendMode
        drawContext.transform.translate(-1f, -1f)
        try {
            drawLayer(layer)
        } finally {
            drawContext.transform.translate(1f, 1f)
        }
    }

    override fun onAttach() {
        highlightLayer = requireGraphicsContext().createGraphicsLayer()
    }

    override fun onDetach() {
        highlightLayer?.let { layer ->
            requireGraphicsContext().releaseGraphicsLayer(layer)
            highlightLayer = null
        }
        clipPath = null
        runtimeShader = null
        recordedShape = null
        recordedSize = Size.Unspecified
    }
}

private fun shapeCornerRadii(
    shape: Shape,
    size: Size,
    layoutDirection: LayoutDirection,
    density: Density,
): FloatArray {
    val maxRadius = size.minDimension / 2f
    val cornerShape = shape as? CornerBasedShape
        ?: return floatArrayOf(maxRadius, maxRadius, maxRadius, maxRadius)
    val isLtr = layoutDirection == LayoutDirection.Ltr
    val topLeft = if (isLtr) cornerShape.topStart.toPx(size, density) else cornerShape.topEnd.toPx(size, density)
    val topRight = if (isLtr) cornerShape.topEnd.toPx(size, density) else cornerShape.topStart.toPx(size, density)
    val bottomRight = if (isLtr) cornerShape.bottomEnd.toPx(size, density) else cornerShape.bottomStart.toPx(size, density)
    val bottomLeft = if (isLtr) cornerShape.bottomStart.toPx(size, density) else cornerShape.bottomEnd.toPx(size, density)
    return floatArrayOf(
        topLeft.fastCoerceAtMost(maxRadius),
        topRight.fastCoerceAtMost(maxRadius),
        bottomRight.fastCoerceAtMost(maxRadius),
        bottomLeft.fastCoerceAtMost(maxRadius),
    )
}

private const val AMBIENT_HIGHLIGHT_SHADER = """
uniform float2 size;
uniform float4 cornerRadii;
layout(color) uniform half4 color;
uniform float angle;
uniform float falloff;

float radiusAt(float2 coord, float4 radii) {
    if (coord.x >= 0.0) {
        if (coord.y <= 0.0) return radii.y;
        else return radii.z;
    } else {
        if (coord.y <= 0.0) return radii.x;
        else return radii.w;
    }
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

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = coord - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);

    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 grad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);
    float2 normal = float2(cos(angle), sin(angle));
    float d = dot(grad, normal);
    float intensity = pow(abs(d), falloff);
    return color * intensity;
}
"""
