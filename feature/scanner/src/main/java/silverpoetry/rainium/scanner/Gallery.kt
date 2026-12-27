package silverpoetry.rainium.scanner

import android.content.ContentResolver
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.IOException

/** Bound both the compressed input and decoded working set, including on Android 8. */
internal fun readGallery(resolver: ContentResolver, uri: Uri): ScanResult? {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT && !uri.authority.isNullOrBlank())
    val bytes = resolver.openInputStream(uri)?.use { stream ->
        val output = java.io.ByteArrayOutputStream()
        val block = ByteArray(16384)
        while (true) {
            val size = stream.read(block)
            if (size < 0) break
            if (size == 0 || output.size() + size > 16 * 1024 * 1024) throw IOException()
            output.write(block, 0, size)
        }
        output.toByteArray()
    } ?: throw IOException()
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    require(opts.outWidth in 1..32768 && opts.outHeight in 1..32768)
    opts.inJustDecodeBounds = false
    opts.inSampleSize = 1
    while (maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize > 2048) opts.inSampleSize *= 2
    val image = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: throw IOException()
    try {
        val pixels = IntArray(image.width * image.height)
        image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
        return QrDecoder().pixels(image.width, image.height, pixels)
    } finally { image.recycle() }
}
