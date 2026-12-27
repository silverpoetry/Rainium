package silverpoetry.rainium.platform

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import silverpoetry.rainium.browser.ShortcutIcon
import silverpoetry.rainium.browser.WallpaperSize
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.MessageDigest

/** Only a bounded square PNG is retained. The source document, its URI and EXIF stay out of backups. */
class ShortcutPicture private constructor(
    val icon: ShortcutIcon.Picture,
    val bitmap: Bitmap,
    private val content: ByteArray,
) {
    fun bytes(): ByteArray = content.copyOf()

    companion object {
        const val MAX_BYTES = 128 * 1024
        const val EDGE = 144

        fun pick(resolver: ContentResolver, uri: Uri): ShortcutPicture {
            val source = decodeWallpaper(resolver, uri, WallpaperSize(EDGE, EDGE))
            return try { fromBitmap(source) } finally { source.recycle() }
        }

        /** Call on the IO dispatcher. No persistent storage is touched until the user saves. */
        fun fromBitmap(source: Bitmap): ShortcutPicture {
            require(!source.isRecycled)
            val size = minOf(source.width, source.height)
            val side = minOf(EDGE, size)
            val x = (source.width - size) / 2
            val y = (source.height - size) / 2
            val tile = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            val encoded = try {
                Canvas(tile).drawBitmap(source, Rect(x, y, x + size, y + size), Rect(0, 0, side, side),
                    Paint(Paint.FILTER_BITMAP_FLAG))
                ByteArrayOutputStream().use {
                    if (!tile.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("Cannot encode site icon")
                    it.toByteArray()
                }
            } finally { tile.recycle() }
            return decode(fingerprint(encoded), encoded)
        }

        private fun fingerprint(bytes: ByteArray): String = buildString(64) {
            val hex = "0123456789abcdef"
            for (b in MessageDigest.getInstance("SHA-256").digest(bytes)) {
                append(hex[(b.toInt() ushr 4) and 15])
                append(hex[b.toInt() and 15])
            }
        }

        fun decode(key: String, bytes: ByteArray): ShortcutPicture {
            val icon = ShortcutIcon.Picture(key)
            require(bytes.size in 1..MAX_BYTES && fingerprint(bytes) == key)
            val info = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, info)
            require(info.outMimeType == "image/png" && info.outWidth in 1..EDGE && info.outWidth == info.outHeight)
            val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
            require(bitmap.width == info.outWidth && bitmap.height == info.outHeight)
            return ShortcutPicture(icon, bitmap, bytes.copyOf())
        }
    }
}
