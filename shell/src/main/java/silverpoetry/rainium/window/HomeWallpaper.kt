package silverpoetry.rainium.window

import android.graphics.Bitmap
import androidx.compose.runtime.*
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
internal fun Bitmap.useDarkStatusIcons(style: WallpaperStyle, size: androidx.compose.ui.unit.IntSize,
    inset: Int, rtl: Boolean): Boolean {
    if (inset <= 0 || size.width <= 0 || size.height <= 0 || isRecycled ||
        config == Bitmap.Config.HARDWARE) return false
    val scale = maxOf(size.width.toFloat() / width, size.height.toFloat() / height)
    val left = (width - size.width / scale) * (if (rtl) 100 - style.horizontal else style.horizontal) / 100f
    val top = (height - size.height / scale) * style.vertical / 100f
    val light = 1f - style.shade / 100f
    var bright = 0
    for (i in 0 until 16) {
        val x = (left + size.width * (if (i < 8) i + 1 else i + 12) / (28f * scale)).toInt().coerceIn(0, width - 1)
        val y = (top + inset * (if (i % 2 == 0) .42f else .58f) / scale).toInt().coerceIn(0, height - 1)
        val p = getPixel(x, y)
        val color = android.graphics.Color.rgb(((p shr 16 and 255) * light).toInt(),
            ((p shr 8 and 255) * light).toInt(), ((p and 255) * light).toInt())
        if (android.graphics.Color.luminance(color) >= .179f) bright++
    }
    return bright > 8
}
