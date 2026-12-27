package silverpoetry.rainium.platform

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import silverpoetry.rainium.browser.WallpaperSize
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

/** The untrusted import and the stored JPEG take the same size checks. Decode off the UI thread. */
private fun plan(w: Int, h: Int, target: WallpaperSize?): WallpaperSize {
    if (w > 0 && h > 0) WallpaperSize(w, h).fit(target)?.let { return it }
    throw IOException("Wallpaper size out of range")
}

@RequiresApi(28)
fun decodeWallpaper(source: ImageDecoder.Source, target: WallpaperSize? = null): Bitmap =
    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        val size = plan(info.size.width, info.size.height, target)
        decoder.setTargetSize(size.width, size.height)
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }

fun decodeWallpaper(file: File, target: WallpaperSize?): Bitmap {
    if (file.length() !in 1..16_777_216L) throw IOException("Invalid wallpaper file")
    return if (Build.VERSION.SDK_INT >= 28) decodeWallpaper(ImageDecoder.createSource(file), target)
    else decodeLegacy(file.readBytes(), target)
}

fun decodeWallpaper(resolver: ContentResolver, uri: Uri, target: WallpaperSize? = null): Bitmap {
    if (uri.scheme != ContentResolver.SCHEME_CONTENT || uri.authority.isNullOrBlank())
        throw IOException("Expected an image from the document picker")
    if (Build.VERSION.SDK_INT >= 28) return decodeWallpaper(ImageDecoder.createSource(resolver, uri), target)
    val source = resolver.openInputStream(uri) ?: throw IOException("Cannot read selected image")
    return source.use {
        val out = ByteArrayOutputStream()
        val block = ByteArray(32768)
        while (true) {
            val count = it.read(block)
            if (count < 0) break
            if (count == 0 || out.size() + count > 16_777_216) throw IOException("Invalid image stream")
            out.write(block, 0, count)
        }
        decodeLegacy(out.toByteArray(), target)
    }
}

fun decodeWallpaper(bytes: ByteArray): Bitmap {
    if (bytes.size !in 1..16_777_216) throw IOException("Invalid wallpaper data")
    return if (Build.VERSION.SDK_INT >= 28) decodeWallpaper(ImageDecoder.createSource(ByteBuffer.wrap(bytes)))
    else decodeLegacy(bytes, null)
}

private fun decodeLegacy(bytes: ByteArray, target: WallpaperSize?): Bitmap {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    val orientation = try {
        ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)
    } catch (_: IOException) { 1 }
    val fit = if (orientation in 5..8 && target != null) WallpaperSize(target.height, target.width) else target
    val size = plan(opts.outWidth, opts.outHeight, fit)
    var sample = 1
    while (opts.outWidth / sample > size.width || opts.outHeight / sample > size.height) sample *= 2
    opts.inJustDecodeBounds = false
    opts.inSampleSize = sample
    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: throw IOException("Image decode failed")
    if (orientation !in 2..8) return decoded
    val transform = Matrix().apply {
        when (orientation) {
            2 -> setScale(-1f, 1f)
            3 -> setRotate(180f)
            4 -> setScale(1f, -1f)
            5 -> { setRotate(90f); postScale(-1f, 1f) }
            6 -> setRotate(90f)
            7 -> { setRotate(-90f); postScale(-1f, 1f) }
            8 -> setRotate(-90f)
        }
    }
    return Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, transform, true)
}
