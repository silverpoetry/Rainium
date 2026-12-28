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
