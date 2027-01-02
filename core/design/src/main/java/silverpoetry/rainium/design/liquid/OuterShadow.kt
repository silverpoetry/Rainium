// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package silverpoetry.rainium.design.liquid

// Adapted from Kyant0/AndroidLiquidGlass — https://github.com/Kyant0/AndroidLiquidGlass (Apache 2.0).

import android.graphics.BlurMaskFilter
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativePaint
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.ceil

@Immutable
internal data class OuterShadow(
    val radius: Dp = 24.dp,
    val offset: DpOffset = DpOffset(0.dp, 4.dp),
    val color: Color = Color.Black.copy(alpha = 0.10f),
    val alpha: Float = 1f,
    val blendMode: BlendMode = DrawScope.DefaultBlendMode,
) {
    companion object {
        @Stable
        val Default: OuterShadow = OuterShadow()
    }
}

internal fun Modifier.outerShadow(
    shape: Shape,
    shadow: () -> OuterShadow? = { OuterShadow.Default },
): Modifier = this then OuterShadowElement(shape, shadow)

private class OuterShadowElement(
    val shape: Shape,
    val shadow: () -> OuterShadow?,
) : ModifierNodeElement<OuterShadowNode>() {

    override fun create(): OuterShadowNode = OuterShadowNode(shape, shadow)

    override fun update(node: OuterShadowNode) {
        node.shape = shape
        node.shadow = shadow
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "outerShadow"
        properties["shape"] = shape
        properties["shadow"] = shadow
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is OuterShadowElement) return false
        return shape == other.shape && shadow == other.shadow
    }

    override fun hashCode(): Int = 31 * shape.hashCode() + shadow.hashCode()
}

private class OuterShadowNode(
    var shape: Shape,
    var shadow: () -> OuterShadow?,
) : Modifier.Node(),
    DrawModifierNode {

    override val shouldAutoInvalidate: Boolean = false

    private var shadowLayer: GraphicsLayer? = null
    private val paint = Paint()
    private var prevMaskRadius = Float.NaN
    private var recordedShape: Shape? = null
    private var recordedSize: Size = Size.Unspecified
    private var recordedDirection: LayoutDirection? = null
    private var recordedRadius = Float.NaN
    private var recordedOffsetX = Float.NaN
    private var recordedOffsetY = Float.NaN
    private var recordedColor: Color = Color.Unspecified
    private var recordedPad = 0f

    override fun ContentDrawScope.draw() {
        val current = shadow()
        val layer = shadowLayer
        if (current != null && layer != null && current.alpha > 0f &&
            current.color.alpha > 0f && size.minDimension > 0f
        ) {
            val radiusPx = current.radius.toPx().coerceAtLeast(0f)
            val offsetX = current.offset.x.toPx()
            val offsetY = current.offset.y.toPx()
            if (radiusPx > 0f || offsetX != 0f || offsetY != 0f) {
                if (
                    recordedShape != shape ||
                    recordedSize != size ||
                    recordedDirection != layoutDirection ||
                    recordedRadius != radiusPx ||
                    recordedOffsetX != offsetX ||
                    recordedOffsetY != offsetY ||
                    recordedColor != current.color
                ) {
                    val outline = shape.createOutline(size, layoutDirection, this)
                    val pad = ceil(radiusPx * 2f + maxOf(abs(offsetX), abs(offsetY)))
                    val layerSize = IntSize(
                        width = ceil(size.width + pad * 2f).toInt().coerceAtLeast(1),
                        height = ceil(size.height + pad * 2f).toInt().coerceAtLeast(1),
                    )
                    paint.color = current.color
                    if (prevMaskRadius != radiusPx) {
                        paint.nativePaint.maskFilter =
                            if (radiusPx > 0f) BlurMaskFilter(radiusPx, BlurMaskFilter.Blur.NORMAL) else null
                        prevMaskRadius = radiusPx
                    }
                    layer.record(size = layerSize) {
                        val tx = pad + offsetX
                        val ty = pad + offsetY
                        drawContext.transform.translate(tx, ty)
                        try {
                            val canvas = drawContext.canvas
                            canvas.drawOutline(outline, paint)
                            canvas.translate(-offsetX, -offsetY)
                            canvas.drawOutline(outline, ClearShadowInteriorPaint)
                            canvas.translate(offsetX, offsetY)
                        } finally {
                            drawContext.transform.translate(-tx, -ty)
                        }
                    }
                    recordedShape = shape
                    recordedSize = size
                    recordedDirection = layoutDirection
                    recordedRadius = radiusPx
                    recordedOffsetX = offsetX
                    recordedOffsetY = offsetY
                    recordedColor = current.color
                    recordedPad = pad
                }

                layer.alpha = current.alpha
                layer.blendMode = current.blendMode
                val pad = recordedPad
                drawContext.transform.translate(-pad, -pad)
                try {
                    drawLayer(layer)
                } finally {
                    drawContext.transform.translate(pad, pad)
                }
            }
        }
        drawContent()
    }

    override fun onAttach() {
        shadowLayer = requireGraphicsContext().createGraphicsLayer().apply {
            compositingStrategy = CompositingStrategy.Offscreen
        }
    }

    override fun onDetach() {
        shadowLayer?.let { layer ->
            requireGraphicsContext().releaseGraphicsLayer(layer)
            shadowLayer = null
        }
        recordedShape = null
        recordedSize = Size.Unspecified
    }
}

private val ClearShadowInteriorPaint: Paint = Paint().apply {
    blendMode = BlendMode.Clear
}
