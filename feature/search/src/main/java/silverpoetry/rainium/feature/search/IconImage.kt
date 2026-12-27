package silverpoetry.rainium.feature.search

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.scale
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/** Decode only a bounded thumbnail. Re-encode pixels without retaining the source URI or EXIF. */
internal object IconImage {
    private const val INPUT_LIMIT = 8 * 1024 * 1024
    private const val SIDE = 144

    fun normalize(input: InputStream): ByteArray {
        val buffer = ByteArray(16384)
        val content = ByteArrayOutputStream()
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            if (n == 0 || content.size() + n > INPUT_LIMIT) throw IOException("Invalid image length")
            content.write(buffer, 0, n)
        }
        val bitmap = decode(content.toByteArray()) ?: throw IOException("Invalid image")
        val scale = SIDE.toFloat() / maxOf(bitmap.width, bitmap.height)
        val resized = if (scale >= 1f) bitmap else bitmap.scale(
            (scale * bitmap.width).toInt().coerceAtLeast(1),
            (scale * bitmap.height).toInt().coerceAtLeast(1), true,
        )
        val output = ByteArrayOutputStream()
        if (!resized.compress(Bitmap.CompressFormat.PNG, 100, output)) throw IOException("Cannot encode icon")
        return output.toByteArray()
    }

    fun decode(bytes: ByteArray): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (options.outWidth !in 1..8192 || options.outHeight !in 1..8192) return null
        options.inJustDecodeBounds = false
        options.inSampleSize = 1
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > SIDE * 2) {
            options.inSampleSize *= 2
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }
}
