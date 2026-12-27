package silverpoetry.rainium.downloads

import java.io.InputStream
import java.security.MessageDigest
import java.util.Base64

/** Immutable local migration record. Never use a display name as a filesystem path.
 * No URL, cookie, storage path or grant is part of the transfer format.
 */
internal class DownloadReceipt private constructor(
    val id: Long, val name: String, val size: Long, val modified: Long, private val sha256: ByteArray,
) {
    fun row(connected: Boolean): Transfer = Transfer(TransferKey.Previous(id), name, TransferState.COMPLETE,
        size, size, modified, connected = connected)

    /** Same-size namesakes are common in Download/. Never attach the wrong bytes. */
    fun matches(input: InputStream, checkActive: () -> Unit): Boolean {
        val digest = MessageDigest.getInstance("SHA-256")
        val block = ByteArray(64 * 1024)
        var received = 0L
        while (true) {
            checkActive()
            val n = input.read(block)
            if (n < 0) break
            if (n == 0 || size - received < n) return false
            digest.update(block, 0, n)
            received += n
        }
        return received == size && MessageDigest.isEqual(sha256, digest.digest())
    }

    companion object {
        const val MAX_RECORD = 2048
        private val hex = Regex("[0-9a-f]{64}")
        fun parse(id: Long, data: String): DownloadReceipt? {
            if (id <= 0L || data.length > MAX_RECORD) return null
            val lines = data.removeSuffix("\n").split('\n')
            if (lines.size != 6 || lines[0] != "v1" || lines[1] != id.toString()) return null
            val count = lines[2].toLongOrNull()?.takeIf { it >= 0L } ?: return null
            val date = lines[3].toLongOrNull()?.takeIf { it in 1..Long.MAX_VALUE / 1000L } ?: return null
            if (!hex.matches(lines[4])) return null
            val bytes = try { Base64.getDecoder().decode(lines[5]) } catch (_: IllegalArgumentException) { return null }
            if (bytes.size !in 1..512) return null
            val name = bytes.toString(Charsets.UTF_8)
            if (name.isBlank() || name in listOf(".", "..") || name.any { it == '/' || it == '\\' ||
                    it.isISOControl() || it.category == CharCategory.FORMAT } ||
                !bytes.contentEquals(name.toByteArray())) return null
            val signature = ByteArray(32) { lines[4].substring(it * 2, it * 2 + 2).toInt(16).toByte() }
            return DownloadReceipt(id, name, count, date * 1000L, signature)
        }
    }
}
