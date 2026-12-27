package silverpoetry.rainium.browser

import kotlin.math.min
import kotlin.math.sqrt

/** Pure pixel budget shared by imports and background thumbnails. Never stretch a crop or
 * decode the original sensor resolution just to discard most of those pixels. */
data class WallpaperSize(val width: Int, val height: Int) {
    init { require(width > 0 && height > 0) }

    fun fit(target: WallpaperSize? = null): WallpaperSize? {
        val area = width.toLong() * height
        if (width > 32_768 || height > 32_768 || area > 120_000_000L) return null
        val budget = minOf(1.0, 3072.0 / maxOf(width, height), sqrt(5_000_000.0 / area))
        val cover = if (target == null) budget else min(budget,
            maxOf(target.width.toDouble() / width, target.height.toDouble() / height))
        return WallpaperSize((width * cover).toInt().coerceAtLeast(1), (height * cover).toInt().coerceAtLeast(1))
    }

    /** Group small inset/resize differences. Rotation and major split-screen changes remain distinct. */
    fun bucket(): WallpaperSize {
        fun edge(n: Int) = (n.coerceAtMost(4096) + 127) / 128 * 128
        return WallpaperSize(edge(width), edge(height))
    }
}
