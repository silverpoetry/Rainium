package silverpoetry.rainium.platform

import android.graphics.Bitmap
import silverpoetry.rainium.browser.HomeLayout
import silverpoetry.rainium.browser.HomeSite
import silverpoetry.rainium.browser.PinResult
import silverpoetry.rainium.browser.ShortcutIcon
import silverpoetry.rainium.browser.HomeStore
import silverpoetry.rainium.browser.WallpaperStyle
import silverpoetry.rainium.browser.IconOrigin
import silverpoetry.rainium.browser.WallpaperSize

/** File-backed preferences and replacement images must commit as one unit. Images remain
 * scoped to the Android owner and must never be embedded in the persisted layout. */
interface HomeImages : HomeStore {
    fun write(layout: HomeLayout, wallpapers: Map<String, Bitmap>, shortcuts: Map<String, ShortcutPicture>)
    fun pin(site: HomeSite, image: ShortcutPicture?): PinResult
    /** Call on the IO dispatcher. Pictures are bound only to shortcuts, never to the entire origin. */
    fun shortcut(icon: ShortcutIcon.Picture): ShortcutPicture?
    fun picture(style: WallpaperStyle, target: WallpaperSize? = null, cacheForDisplay: Boolean = true): Bitmap?
    /** A non-blocking lookup. Never performs I/O or waits for a decode. */
    fun preview(style: WallpaperStyle, target: WallpaperSize): Bitmap?
    fun releasePreview()
}

/** Main-thread API. All lookups are local and return immutable images. */
interface SiteIcons {
    /** Memory only. A hit lets a recycled row draw its first frame without a placeholder. */
    fun cached(origin: IconOrigin): Bitmap? = null
    fun observe(origin: IconOrigin, update: (Bitmap?) -> Unit): AutoCloseable
    fun record(origin: IconOrigin, icon: Bitmap)
    /** Only committed automatic shortcuts outlive a browsing-data clear. */
    fun homeSites(sites: List<HomeSite>)
    fun clear()
}

/** Explicit import only. The caller owns the preview until a successful save. */
data class WallpaperImage(val bitmap: Bitmap, val credit: String = "")
