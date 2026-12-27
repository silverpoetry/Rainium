package silverpoetry.rainium.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import silverpoetry.rainium.browser.DirectMedia
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.net.CookieHandler
import java.net.HttpURLConnection
import java.net.URI

/** Per-request transport for playlists, variants, init files and chunks. No ambient credentials. */
@UnstableApi
internal class HlsSource(private val root: DirectMedia, private val manifest: Boolean) : BaseDataSource(true) {
    private var connection: HttpURLConnection? = null
    private var stream: InputStream? = null
    private var address: Uri? = null
    private var remaining = 0L

    override fun getUri(): Uri? = address

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        val uri = try { URI(dataSpec.uri.toString()) } catch (_: Exception) { throw IOException("Invalid media URL") }
        if (!root.permitsChild(uri) || CookieHandler.getDefault() != null ||
            dataSpec.httpMethod != DataSpec.HTTP_METHOD_GET || dataSpec.position < 0 ||
            dataSpec.position > (64L shl 30)) throw IOException("Invalid HLS request")
        val request = uri.toURL().openConnection() as HttpURLConnection
        connection = request
        try {
            request.instanceFollowRedirects = false
            request.connectTimeout = 5000
            request.readTimeout = 5000
            request.useCaches = false
            request.setRequestProperty("Accept-Encoding", "identity")
            request.setRequestProperty("User-Agent", "LocalMedia/1")
            val range = dataSpec.position != 0L || dataSpec.length != C.LENGTH_UNSET.toLong()
            val limit = if (manifest) 512 * 1024 else 32 * 1024 * 1024
            if (range) {
                val last = when (dataSpec.length) {
                    -1L -> ""
                    in 1L..limit.toLong() -> (dataSpec.position + dataSpec.length - 1).toString()
                    else -> throw IOException("Invalid requested length")
                }
                request.setRequestProperty("Range", "bytes=" + dataSpec.position + "-" + last)
            }
            if (request.responseCode != (if (range) 206 else 200) ||
                request.contentEncoding?.equals("identity", true) == false) throw IOException("HLS response rejected")
            val size = request.contentLengthLong
            if (size !in -1L..limit.toLong() || size == 0L) throw IOException("Invalid HLS length")
            if (range) {
                val expected = "bytes " + dataSpec.position + "-" + (dataSpec.position + size - 1) + "/"
                if (size < 1 || request.getHeaderField("Content-Range")?.startsWith(expected) != true ||
                    (dataSpec.length != -1L && size != dataSpec.length)) throw IOException("Invalid HLS range")
            }
            val input = request.inputStream
            stream = if (manifest) {
                val bytes = input.use { HlsPlaylist.read(it, limit) }
                remaining = bytes.size.toLong()
                ByteArrayInputStream(bytes)
            } else {
                remaining = if (size < 0) limit.toLong() else size
                input
            }
            address = dataSpec.uri
            transferStarted(dataSpec)
            return if (manifest) remaining else size
        } catch (_: IOException) {
            close()
            throw IOException("HLS resource unavailable")
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val count = stream?.read(buffer, offset, minOf(length, remaining.toInt())) ?: throw IOException("Closed")
        if (count > 0) {
            remaining -= count
            bytesTransferred(count)
        }
        return count
    }

    override fun close() {
        try {
            stream?.close()
        } finally {
            stream = null
            connection?.disconnect()
            connection = null
            if (address != null) {
                address = null
                transferEnded()
            }
        }
    }
}
