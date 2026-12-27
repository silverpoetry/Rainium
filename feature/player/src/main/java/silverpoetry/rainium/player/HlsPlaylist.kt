package silverpoetry.rainium.player

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

internal object HlsPlaylist {
    fun read(input: InputStream, limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val block = ByteArray(8192)
        while (true) {
            val count = input.read(block)
            if (count < 0) break
            if (output.size() + count > limit) throw IOException("Playlist too large")
            output.write(block, 0, count)
        }
        val bytes = output.toByteArray()
        val lines = bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
            .lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.firstOrNull() != "#EXTM3U" || lines.size > 16384 ||
            lines.any { it.startsWith("#EXT-X-KEY:") || it.startsWith("#EXT-X-SESSION-KEY:") ||
                it.startsWith("#EXT-X-CONTENT-STEERING:") || it.startsWith("#EXT-X-PART:") } ||
            (lines.none { it.startsWith("#EXT-X-STREAM-INF:") } && "#EXT-X-ENDLIST" !in lines)) {
            throw IOException("Expected an unencrypted on-demand playlist")
        }
        return bytes
    }
}
