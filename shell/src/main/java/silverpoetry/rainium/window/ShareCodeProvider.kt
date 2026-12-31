package silverpoetry.rainium.window

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import silverpoetry.rainium.scanner.ShareCode
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.util.UUID

/** Read-only URI grants. A chooser can open a preview before the receiver reads
 * the image. Keep the last few PNGs in memory, never the URL or a gallery file. */
class ShareCodeProvider : ContentProvider() {
    override fun onCreate() = true
    override fun getType(uri: Uri) = "image/png"
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?): MatrixCursor {
        val columns = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val data = synchronized(images) { images[uri] }
        return MatrixCursor(columns.toList().toTypedArray(), 1).apply {
            if (data != null) addRow(columns.map {
                when (it) {
                    OpenableColumns.DISPLAY_NAME -> "Rainium-QR.png"
                    OpenableColumns.SIZE -> data.size
                    else -> null
                }
            })
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException()
        val data = synchronized(images) { images[uri] } ?: throw FileNotFoundException()
        return openPipeHelper(uri, "image/png", null, data) { fd, _, _, _, bytes ->
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(fd).use { it.write(bytes) }
            } catch (_: IOException) { /* Receiver closed its preview. */ }
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?): Int =
        throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?): Int =
        throw UnsupportedOperationException()

    companion object {
        private val images = linkedMapOf<Uri, ByteArray>()

        internal fun create(context: Context, url: String): Uri? {
            val bitmap = ShareCode.bitmap(url) ?: return null
            val out = ByteArrayOutputStream()
            try {
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) return null
            } finally { bitmap.recycle() }
            val uri = Uri.Builder().scheme("content").authority(context.packageName + ".sharecode")
                .appendPath(UUID.randomUUID().toString()).appendPath("Rainium-QR.png").build()
            synchronized(images) {
                if (images.size >= 8) images.remove(images.keys.first())
                images[uri] = out.toByteArray()
            }
            Handler(Looper.getMainLooper()).postDelayed({
                synchronized(images) { images.remove(uri) }
            }, 10 * 60_000L)
            return uri
        }
    }
}
