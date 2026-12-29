package silverpoetry.rainium.window

import android.graphics.Bitmap
import androidx.core.graphics.get
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import silverpoetry.rainium.browser.WallpaperStyle
import silverpoetry.rainium.browser.WallpaperCrop

internal enum class ClockContrast(val ink: Color) {
    LIGHT(Color.White), DARK(Color(0xFF101820)), MIXED(Color.White)
}

internal val WallpaperStyle.solidColor: Color? get() = solid?.let { Color(it or 0xFF000000.toInt()) }
internal val WallpaperStyle.solidInk: Color? get() = solidColor?.let {
    if (it.luminance() >= .179f) ClockContrast.DARK.ink else Color.White
}

/** Sample only the clock area in the rendered crop, including the user's shade. */
internal fun clockContrast(bitmap: Bitmap?, style: WallpaperStyle, viewport: Rect, clock: Rect): ClockContrast {
    style.solidInk?.let { return if (it == Color.White) ClockContrast.LIGHT else ClockContrast.DARK }
    if (bitmap == null || viewport.isEmpty || clock.isEmpty) return ClockContrast.LIGHT
    val crop = WallpaperCrop(viewport.width.toInt(), viewport.height.toInt(), bitmap.width, bitmap.height)
    val left = clock.center.x - viewport.left + crop.overflowX * style.horizontal / 100f
    val top = clock.top - viewport.top + crop.overflowY * style.vertical / 100f
    val span = minOf(clock.width, clock.height * 2.4f)
    val light = 1f - style.shade / 100f
    var min = 1f
    var max = 0f
    for (row in 0..4) for (col in -4..4) {
        val x = ((left + span * col / 9f) / crop.scale).toInt().coerceIn(0, bitmap.width - 1)
        val y = ((top + clock.height * (row + .5f) / 5f) / crop.scale).toInt().coerceIn(0, bitmap.height - 1)
        val sample = Color(bitmap[x, y])
        val luminance = Color(sample.red * light, sample.green * light, sample.blue * light).luminance()
        min = minOf(min, luminance)
        max = maxOf(max, luminance)
    }
    return when {
        max <= .18f -> ClockContrast.LIGHT
        min >= .22f -> ClockContrast.DARK
        else -> ClockContrast.MIXED
    }
}
