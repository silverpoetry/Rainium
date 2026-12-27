package silverpoetry.rainium.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import silverpoetry.rainium.browser.DirectMedia
import java.io.DataInputStream
import java.io.IOException
import java.net.CookieHandler
import java.net.HttpURLConnection

/** One bounded page of the original resource. No redirects, disk cache, cookies or referrer. */
@UnstableApi
internal class RangeSource(private val source: DirectMedia) : BaseDataSource(true) {
    private val cache = ByteArray(256 * 1024)
    private var start = -1L
    private var count = 0
    private var length = -1L
    private var validator: String? = null
    private var cursor = 0L
    private var remaining = 0L
    private var address: Uri? = null

    override fun getUri(): Uri? = address

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        if (address != null || dataSpec.uri.toString() != source.uri.toASCIIString() ||
            dataSpec.httpMethod != DataSpec.HTTP_METHOD_GET || dataSpec.position < 0) throw IOException("Invalid media request")
        if (length < 0) fetch(0L)
        cursor = dataSpec.position
        if (cursor > length) throw IOException("Invalid media position")
        remaining = if (dataSpec.length == C.LENGTH_UNSET.toLong()) length - cursor
            else minOf(dataSpec.length, length - cursor)
        address = dataSpec.uri
        transferStarted(dataSpec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (address == null) throw IOException("Closed")
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        if (cursor < start || cursor >= start + count) fetch(cursor)
        val index = (cursor - start).toInt()
        val copied = minOf(length, count - index, remaining.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        cache.copyInto(buffer, offset, index, index + copied)
        cursor += copied
        remaining -= copied
        bytesTransferred(copied)
        return copied
    }

    private fun fetch(position: Long) {
        if (CookieHandler.getDefault() != null) throw IOException("Isolated fetch unavailable")
        val end = minOf(position + cache.size - 1, if (length > 0) length - 1 else Long.MAX_VALUE)
        val connection = source.uri.toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.setRequestProperty("Accept-Encoding", "identity")
            connection.setRequestProperty("Range", "bytes=$position-$end")
            validator?.let { connection.setRequestProperty("If-Range", it) }
            val status = connection.responseCode
            val range = connection.getHeaderField("Content-Range")
            val total = when {
                status == 206 && range != null -> range.substringAfter('/').toLongOrNull()
                status == 200 && position == 0L && range == null &&
                    connection.contentLengthLong in 1..cache.size.toLong() -> connection.contentLengthLong
                else -> null
            } ?: throw IOException("Range unavailable")
            val last = minOf(end, total - 1)
            val size = (last - position + 1).toInt()
            if (total !in 1..MAX_SIZE || size !in 1..cache.size || (length >= 0 && total != length) ||
                (status == 206 && range != "bytes $position-$last/$total") || connection.contentLength != size ||
                connection.contentEncoding?.equals("identity", true) == false) throw IOException("Invalid media response")
            val tag = connection.getHeaderField("ETag")?.takeIf { it.startsWith('"') && it.endsWith('"') }
            if (validator != null && tag != validator) throw IOException("Video changed")
            count = 0
            DataInputStream(connection.inputStream).use { it.readFully(cache, 0, size) }
            if (position == 0L && !container(cache, size)) throw IOException("Unsupported container")
            validator = tag
            length = total
            start = position
            count = size
        } finally { connection.disconnect() }
    }

    override fun close() {
        if (address == null) return
        address = null
        transferEnded()
    }

    private companion object {
        const val MAX_SIZE = 64L * 1024 * 1024 * 1024
        fun container(data: ByteArray, length: Int): Boolean = length >= 12 &&
            (String(data, 4, 4, Charsets.US_ASCII) == "ftyp" ||
                data[0] == 0x1a.toByte() && data[1] == 0x45.toByte() &&
                data[2] == 0xdf.toByte() && data[3] == 0xa3.toByte())
    }
}
