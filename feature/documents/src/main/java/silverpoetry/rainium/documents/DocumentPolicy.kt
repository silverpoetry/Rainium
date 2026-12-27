package silverpoetry.rainium.documents

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.util.Locale
import kotlin.math.min
import kotlin.math.sqrt

enum class DocumentKind { PDF, IMAGE, TEXT }

data class PageSize(val width: Int, val height: Int) {
    init { require(width in 1..100_000 && height in 1..100_000) }
    val pixels get() = width.toLong() * height
    fun fit(bound: Int, quality: Float = 1f): PageSize {
        require(bound > 0 && quality.isFinite() && quality > 0)
        val ceiling = min(bound.toDouble() * quality, 4096.0)
        val scale = min(ceiling / maxOf(width, height), sqrt(MAX_PIXELS.toDouble() / pixels))
        return PageSize((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1))
    }

    internal val packed: Long get() = (width.toLong() shl 32) or height.toLong()
    companion object {
        const val MAX_PIXELS = 3_600_000
        internal fun unpack(value: Long) = PageSize((value ushr 32).toInt(), value.toInt())
    }
}

object DocumentPolicy {
    const val MAX_DOCUMENT = 128L * 1024 * 1024
    const val MAX_TEXT = 2L * 1024 * 1024

    val pickerTypes get() = arrayOf("application/pdf", "image/*", "text/*", "application/json", "application/xml")

    fun kind(name: String, mime: String?): DocumentKind? {
        val type = mime.orEmpty().substringBefore(';').trim().lowercase(Locale.ROOT)
        val suffix = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when {
            type == "application/pdf" -> DocumentKind.PDF
            type == "image/svg+xml" || type.startsWith("text/") ||
                type in setOf("application/json", "application/xml", "application/xhtml+xml") -> DocumentKind.TEXT
            type in setOf("image/jpeg", "image/png", "image/webp", "image/gif", "image/bmp",
                "image/heif", "image/heic", "image/avif") -> DocumentKind.IMAGE
            type !in setOf("", "application/octet-stream") -> null
            suffix == "pdf" -> DocumentKind.PDF
            suffix in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif") -> DocumentKind.IMAGE
            suffix in setOf("txt", "log", "md", "xml", "html", "htm", "json", "csv", "srt", "vtt", "svg") -> DocumentKind.TEXT
            else -> null
        }
    }

    internal fun copy(input: InputStream, output: OutputStream, limit: Long, check: () -> Unit) {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            check()
            val n = input.read(buffer)
            if (n < 0) break
            if (n == 0) throw IOException("文件读取中断")
            total += n
            if (total > limit) throw IOException("文件过大")
            output.write(buffer, 0, n)
        }
    }

    private fun decode(bytes: ByteArray, start: Int, charset: Charset) =
        charset.newDecoder().decode(ByteBuffer.wrap(bytes, start, bytes.size - start)).toString()

    internal fun text(input: InputStream, check: () -> Unit): List<String> {
        val storage = ByteArrayOutputStream()
        copy(input, storage, MAX_TEXT, check)
        val bytes = storage.toByteArray()
        val decoded = when {
            bytes.size >= 2 && bytes[0] == (-1).toByte() && bytes[1] == (-2).toByte() -> decode(bytes, 2, Charsets.UTF_16LE)
            bytes.size >= 2 && bytes[0] == (-2).toByte() && bytes[1] == (-1).toByte() -> decode(bytes, 2, Charsets.UTF_16BE)
            else -> try {
                decode(bytes, 0, Charsets.UTF_8).removePrefix("\uFEFF")
            } catch (_: CharacterCodingException) {
                decode(bytes, 0, Charset.forName("GB18030"))
            }
        }
        if ('\u0000' in decoded) throw IOException("无法显示二进制文件")
        if (decoded.isEmpty()) return emptyList()
        // Bound each text layout even for a minified document with no newlines.
        val parts = ArrayList<String>()
        var start = 0
        while (start < decoded.length) {
            check()
            var end = (start + 4096).coerceAtMost(decoded.length)
            if (end < decoded.length) {
                val lineBreak = (end - 1 downTo start + 2048).firstOrNull { decoded[it] == '\n' } ?: -1
                if (lineBreak >= start + 2048) end = lineBreak + 1
                else if (decoded[end - 1].isHighSurrogate()) end--
            }
            parts += decoded.substring(start, end)
            start = end
        }
        return parts
    }
}
