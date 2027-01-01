package silverpoetry.rainium.scanner

import kotlin.math.roundToInt

/** A center-cropped preview. Mapping is done in sensor space, including any digital crop. */
internal data class SensorArea(val left: Int, val top: Int, val width: Int, val height: Int) {
    fun crop(zoom: Float): SensorArea {
        if (zoom <= 1f) return this
        val w = ((width / zoom).toInt() and -2).coerceIn(2, width)
        val h = ((height / zoom).toInt() and -2).coerceIn(2, height)
        return SensorArea(left + (width - w) / 2, top + (height - h) / 2, w, h)
    }

    fun meter(x: Float, y: Float, viewWidth: Int, viewHeight: Int,
        streamWidth: Int, streamHeight: Int, rotation: Int): SensorArea {
        val swapped = rotation % 180 != 0
        val fill = maxOf(viewWidth.toFloat() / (if (swapped) streamHeight else streamWidth),
            viewHeight.toFloat() / (if (swapped) streamWidth else streamHeight))
        val scale = minOf(width.toFloat() / streamWidth, height.toFloat() / streamHeight) / fill
        val dx = (x - viewWidth / 2f) * scale
        val dy = (y - viewHeight / 2f) * scale
        val sx = when (rotation) { 90 -> dy; 180 -> -dx; 270 -> -dy; else -> dx }
        val sy = when (rotation) { 90 -> -dx; 180 -> -dy; 270 -> dx; else -> dy }
        val side = (minOf(width, height) * .13f).roundToInt().coerceAtLeast(1)
        return SensorArea(left + ((width - side) / 2f + sx).roundToInt().coerceIn(0, width - side),
            top + ((height - side) / 2f + sy).roundToInt().coerceIn(0, height - side), side, side)
    }
}
