package silverpoetry.rainium.documents

import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SharedMemory
import androidx.annotation.RequiresApi
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** No profile, filesystem paths, network or URI grants. Every binding owns one isolated process. */
class DocumentService : Service() {
    private var renderer: AutoCloseable? = null

    override fun onBind(intent: Intent): android.os.IBinder? {
        if (Build.VERSION.SDK_INT < 29 || !Process.isIsolated() || renderer != null) return null
        return Raster().also { renderer = it }
    }

    override fun onDestroy() {
        renderer?.close()
        renderer = null
        super.onDestroy()
    }
}

@RequiresApi(29)
private class Raster : IDocumentRenderer.Stub(), AutoCloseable {
    private var pdf: PdfRenderer? = null
    private var source: ByteBuffer? = null
    private var imageSize: PageSize? = null
    private var used = false

    @Synchronized override fun open(document: ParcelFileDescriptor, isPdf: Boolean): Int {
        if (used) { document.close(); return 0 }
        used = true
        return try {
            if (document.statSize !in 1..DocumentPolicy.MAX_DOCUMENT) throw IOException()
            if (isPdf) {
                val reader = PdfRenderer(document)
                pdf = reader
                reader.pageCount
            } else {
                val file = ParcelFileDescriptor.AutoCloseInputStream(document).use { input ->
                    val channel = input.channel
                    channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size())
                }
                val sample = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file.duplicate())) { decoder, info, _ ->
                    val size = PageSize(info.size.width, info.size.height)
                    if (size.pixels > 160_000_000L) throw IOException()
                    imageSize = size
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.setTargetSize(1, 1)
                }
                sample.recycle()
                source = file
                1
            }
        } catch (_: IOException) {
            document.close()
            0
        } catch (_: RuntimeException) {
            document.close()
            0
        }
    }

    @Synchronized override fun dimensions(pageIndex: Int): Long {
        val reader = pdf
        return if (reader == null) {
            require(pageIndex == 0)
            checkNotNull(imageSize).packed
        } else reader.openPage(pageIndex).use { PageSize(it.width, it.height).packed }
    }

    @Synchronized override fun draw(pageIndex: Int, width: Int, height: Int, pixels: SharedMemory): Boolean =
        pixels.use {
            val size = PageSize(width, height)
            require(size.pixels <= PageSize.MAX_PIXELS && size.pixels * 4 == pixels.size.toLong())
            val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                val reader = pdf
                if (reader != null) {
                    reader.openPage(pageIndex).use { page ->
                        image.eraseColor(Color.WHITE)
                        page.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                } else {
                    require(pageIndex == 0)
                    val input = ImageDecoder.createSource(checkNotNull(source).duplicate())
                    val decoded = ImageDecoder.decodeBitmap(input) { decoder, _, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        decoder.setTargetSize(width, height)
                    }
                    try {
                        Canvas(image).drawBitmap(decoded, null, Rect(0, 0, width, height), null)
                    } finally { decoded.recycle() }
                }
                val bytes = pixels.mapReadWrite()
                try { image.copyPixelsToBuffer(bytes) } finally { SharedMemory.unmap(bytes) }
                true
            } catch (_: IOException) {
                false
            } catch (_: IllegalStateException) {
                false
            } finally { image.recycle() }
        }

    @Synchronized override fun close() {
        pdf?.close()
        pdf = null
        imageSize = null
        source = null
    }
}
