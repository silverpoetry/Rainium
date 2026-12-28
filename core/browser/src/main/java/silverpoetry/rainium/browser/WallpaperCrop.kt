package silverpoetry.rainium.browser

import kotlin.math.roundToInt

/** The overflow of a centre-cropped bitmap in viewport pixels. */
class WallpaperCrop(width: Int, height: Int, imageWidth: Int, imageHeight: Int) {
    init { require(width > 0 && height > 0 && imageWidth > 0 && imageHeight > 0) }

    val scale = maxOf(width.toFloat() / imageWidth, height.toFloat() / imageHeight)
    val overflowX = (imageWidth * scale).roundToInt() - width
    val overflowY = (imageHeight * scale).roundToInt() - height

    fun pan(start: WallpaperStyle, dx: Float, dy: Float) = start.copy(
        horizontal = shift(start.horizontal, dx, overflowX),
        vertical = shift(start.vertical, dy, overflowY),
    )

    private fun shift(value: Int, delta: Float, overflow: Int) =
        if (overflow <= 0) value else (value - delta * 100f / overflow).roundToInt().coerceIn(0, 100)
}
