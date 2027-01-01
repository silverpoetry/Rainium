package silverpoetry.rainium.window

import android.graphics.Bitmap
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import silverpoetry.rainium.browser.WallpaperStyle
import silverpoetry.rainium.browser.WallpaperSize
import silverpoetry.rainium.platform.HomeImages

internal data class HomeWallpaper(val image: Bitmap?, val ready: Boolean)

/** A different key (including entering private mode) never paints the previous picture.
 * A size change can reuse the same picture while the corrected resolution is loading. */
@Composable
internal fun rememberWallpaper(store: HomeImages?, style: WallpaperStyle, target: WallpaperSize?,
    replacement: Bitmap?, cacheForDisplay: Boolean = true): HomeWallpaper {
    if (store == null || target == null || style.picture == null) return HomeWallpaper(null, true)
    if (replacement != null) return HomeWallpaper(replacement, true)
    return key(store, style.picture) {
        val initial = store.preview(style, target)
        produceState(HomeWallpaper(initial, initial != null), target) {
            val image = store.preview(style, target) ?: withContext(Dispatchers.IO) { store.picture(style, target, cacheForDisplay) }
            value = HomeWallpaper(image, true)
        }.value
    }
}

// Mirror HomeBackdrop's crop and the user's shade. Keep the wallpaper continuous
// under the status bar and change only the system icons. Sample the two ends of
// the inset once per image/framing change, away from a central camera cutout.
internal fun Bitmap.useDarkStatusIcons(style: WallpaperStyle, size: IntSize, inset: Int, rtl: Boolean) =
    brightBand(style, size, inset, rtl, status = true)

/** Share the decoded photo and crop, never read pixels from the window. */
internal class HomePhoto(val bitmap: Bitmap, val style: WallpaperStyle, val size: IntSize, val rtl: Boolean) {
    fun inkAt(centre: Int, left: Float = 0f, width: Float = size.width.toFloat()): Color =
        if (bitmap.brightBand(style, size, centre, rtl, status = false, start = left, span = width))
            ClockContrast.DARK.ink else Color.White
}

internal val LocalHomePhoto = compositionLocalOf<HomePhoto?> { null }

private fun Bitmap.brightBand(style: WallpaperStyle, size: IntSize, inset: Int, rtl: Boolean,
    status: Boolean, start: Float = 0f, span: Float = size.width.toFloat()): Boolean {
    if (inset <= 0 || size.width <= 0 || size.height <= 0 || isRecycled ||
        config == Bitmap.Config.HARDWARE) return false
    val scale = maxOf(size.width.toFloat() / width, size.height.toFloat() / height)
    val left = (width - size.width / scale) * (if (rtl) 100 - style.horizontal else style.horizontal) / 100f
    val top = (height - size.height / scale) * style.vertical / 100f
    val light = 1f - style.shade / 100f
    var bright = 0
    for (i in 0 until 16) {
        val col = if (status) (if (i < 8) i + 1 else i + 12) / 28f else (i + 1) / 17f
        val row = if (status) inset * (if (i % 2 == 0) .42f else .58f)
            else inset + size.height * (if (i % 2 == 0) -.012f else .012f)
        val x = (left + (start + span * col) / scale).toInt().coerceIn(0, width - 1)
        val y = (top + row / scale).toInt().coerceIn(0, height - 1)
        val p = getPixel(x, y)
        val color = android.graphics.Color.rgb(((p shr 16 and 255) * light).toInt(),
            ((p shr 8 and 255) * light).toInt(), ((p and 255) * light).toInt())
        if (android.graphics.Color.luminance(color) >= .179f) bright++
    }
    return bright > 8
}
