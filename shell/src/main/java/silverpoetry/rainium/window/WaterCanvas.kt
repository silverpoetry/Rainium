package silverpoetry.rainium.window

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.PathParser

/** The normal home records this once in its graphics layer. The editor uses a
 * separate canvas on a worker, with the same placement and no shared paint. */
internal fun DrawScope.drawRain(privateMode: Boolean) {
    if (size.isEmpty()) return
    val aspect = size.width / size.height
    val viewWidth = (aspect * 1840f).coerceIn(440f, 1600f)
    val viewHeight = viewWidth / aspect
    val scale = size.width / viewWidth
    drawIntoCanvas {
        val surface = it.nativeCanvas
        val save = surface.save()
        try {
            surface.clipRect(0f, 0f, size.width, size.height)
            surface.scale(scale, scale)
            // Reveal more water on tall screens. Retain the focal point on
            // split screens and center the two subjects of the night scene.
            val left = (1600f - viewWidth) * if (privateMode) .65f else .8f
            val top = if (viewHeight > 1000f) (1000f - viewHeight) * .62f
                else (1000f - viewHeight) * .83f
            surface.translate(-left, -top)
            WaterCanvas(surface).paint(privateMode, aspect < .85f)
        } finally {
            surface.restoreToCount(save)
        }
    }
}

private class WaterCanvas(private val canvas: Canvas) : RainArtwork() {
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val parser = PathParser()

    override fun offset(dx: Int) = canvas.translate(dx.toFloat(), 0f)

    override fun ink(argb: Long) {
        brush.shader = null
        brush.color = argb.toInt()
    }

    override fun linear(x: Int, y: Int, endX: Int, endY: Int, vararg colors: Long) {
        brush.alpha = 255
        brush.shader = LinearGradient(x.toFloat(), y.toFloat(), endX.toFloat(), endY.toFloat(),
            IntArray(colors.size) { colors[it].toInt() }, null, Shader.TileMode.CLAMP)
    }

    override fun radial(x: Int, y: Int, radius: Int, vararg colors: Long) {
        brush.alpha = 255
        brush.shader = RadialGradient(x.toFloat(), y.toFloat(), radius.toFloat(),
            IntArray(colors.size) { colors[it].toInt() }, null, Shader.TileMode.CLAMP)
    }

    private fun style(stroke: Float): Paint {
        brush.style = if (stroke > 0) Paint.Style.STROKE else Paint.Style.FILL
        brush.strokeWidth = stroke
        return brush
    }

    override fun path(commands: String, stroke: Float) {
        canvas.drawPath(parser.parsePathString(commands).toPath().asAndroidPath(), style(stroke))
    }

    override fun oval(x: Int, y: Int, rx: Int, ry: Int, stroke: Float) {
        canvas.drawOval((x - rx).toFloat(), (y - ry).toFloat(),
            (x + rx).toFloat(), (y + ry).toFloat(), style(stroke))
    }
}
