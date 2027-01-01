package silverpoetry.rainium.downloads

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class PreviewType { PHOTO, VIDEO, AUDIO, PACKAGE }

internal data class PreviewKey(
    val key: TransferKey, val modified: Long, val length: Long, val name: String,
    val type: PreviewType, val edge: Int,
) {
    override fun toString() = "PreviewKey($type)"
}

internal fun Transfer.previewKey(type: PreviewType?, edge: Int): PreviewKey? {
    if (type == null || state != TransferState.COMPLETE || length <= 0 ||
        key !is TransferKey.SystemJob && key !is TransferKey.Published) return null
    return PreviewKey(key, modifiedMillis, length, name, type, edge.coerceIn(1, 384))
}

internal fun previewBounds(w: Int, h: Int, edge: Int): Pair<Int, Int> {
    require(w > 0 && h > 0 && w.toLong() * h <= 120_000_000 && edge in 1..384)
    // Keep detail along the short side but don't allocate the full width of a panorama.
    val scale = minOf(1.0, edge.toDouble() / min(w, h), edge * 3.0 / max(w, h))
    return max(1, (w * scale).roundToInt()) to max(1, (h * scale).roundToInt())
}

/** One downloads screen owns this cache. Only already published, local downloads are eligible. */
class DownloadPreviews(context: Context, private val manager: AndroidDownloads) {
    private val app = context.applicationContext
    private val resolver = app.contentResolver
    private val cache = object : LruCache<PreviewKey, Bitmap>(6 * 1024 * 1024) {
        override fun sizeOf(key: PreviewKey, value: Bitmap) = value.allocationByteCount
    }

    fun cached(item: Transfer, type: PreviewType?, edge: Int): Bitmap? =
        item.previewKey(type, edge)?.let { cache.get(it) }

    /** Blocking, call on a bounded worker dispatcher. Never look up the download's web address. */
    fun load(item: Transfer, type: PreviewType, edge: Int): Bitmap? {
        val key = item.previewKey(type, edge) ?: return null
        cache.get(key)?.let { return it }
        if (Build.VERSION.SDK_INT < 28) return null
        return try {
            val uri = manager.previewUri(key.key)
            val bitmap = when (type) {
                PreviewType.PHOTO -> decode(ImageDecoder.createSource(resolver, uri), key.edge)
                PreviewType.VIDEO, PreviewType.AUDIO -> media(uri, type, key.edge)
                PreviewType.PACKAGE -> packageIcon(uri, key.edge)
            } ?: return null
            cache.put(key, bitmap)
            bitmap
        } catch (_: IOException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    @androidx.annotation.RequiresApi(28)
    private fun decode(source: ImageDecoder.Source, edge: Int): Bitmap =
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val (w, h) = previewBounds(info.size.width, info.size.height, edge)
            decoder.setTargetSize(w, h)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }

    @androidx.annotation.RequiresApi(28)
    private fun media(uri: Uri, type: PreviewType, edge: Int): Bitmap? {
        resolver.openFileDescriptor(uri, "r")?.use { file ->
            val reader = MediaMetadataRetriever()
            try {
                reader.setDataSource(file.fileDescriptor)
                if (type == PreviewType.AUDIO) {
                    val bytes = reader.embeddedPicture ?: return null
                    if (bytes.size > 8 * 1024 * 1024) return null
                    return decode(ImageDecoder.createSource(ByteBuffer.wrap(bytes)), edge)
                }
                val w = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
                val h = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
                val (width, height) = previewBounds(w ?: edge, h ?: edge, edge)
                return reader.getScaledFrameAtTime(-1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, width, height)
            } finally {
                reader.release()
            }
        }
        return null
    }

    @Suppress("DEPRECATION")
    private fun packageIcon(uri: Uri, edge: Int): Bitmap? {
        // Keep the descriptor open while Android reads resources. Don't copy large APKs into cache.
        resolver.openFileDescriptor(uri, "r")?.use { file ->
            val path = "/proc/self/fd/" + file.fd
            val pm = app.packageManager
            val info = pm.getPackageArchiveInfo(path, 0)?.applicationInfo ?: return null
            if (info.icon == 0) return null
            info.sourceDir = path
            info.publicSourceDir = path
            val icon = pm.getDrawable(info.packageName, info.icon, info) ?: return null
            return Bitmap.createBitmap(edge, edge, Bitmap.Config.ARGB_8888).also {
                icon.setBounds(0, 0, edge, edge)
                icon.draw(Canvas(it))
            }
        }
        return null
    }
}
