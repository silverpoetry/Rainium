package silverpoetry.rainium.downloads

import java.security.MessageDigest
import java.util.Base64
import org.junit.Assert.*
import org.junit.Test

class DownloadReceiptTest {
    private val data = "local data".toByteArray()
    private fun record(name: String = "测试.zip"): String {
        val hex = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
        return "v1\n73\n" + data.size + "\n1750000123\n" + hex + "\n" +
            Base64.getEncoder().encodeToString(name.toByteArray()) + "\n"
    }

    @Test fun previousIsNeverADeleteTarget() {
        val file = requireNotNull(DownloadReceipt.parse(73, record()))
        val imported = file.row(false)
        val current = imported.copy(key = TransferKey.Published(73))
        val batch = TransferSelection(listOf(imported, current))
        assertEquals(1, batch.complete)
        assertEquals(1, batch.previous)
        assertNotEquals(current.recordId(), imported.recordId())
        assertFalse(current.matchesForRemoval(imported))
        assertTrue(imported.matchesForRemoval(file.row(true)))
    }

    @Test fun denyWrongFileAndPathLikeRecords() {
        val file = requireNotNull(DownloadReceipt.parse(73, record()))
        assertTrue(file.matches(data.inputStream()) {})
        assertFalse(file.matches(data.reversedArray().inputStream()) {})
        assertFalse(file.matches((data + byteArrayOf(1)).inputStream()) {})
        assertFalse(file.matches(data.copyOfRange(2, 6).inputStream()) {})
        assertNull(DownloadReceipt.parse(72, record()))
        assertNull(DownloadReceipt.parse(73, record() + "injection"))
        assertNull(DownloadReceipt.parse(73, record("../other")))
        assertNull(DownloadReceipt.parse(73, record("a\u202eb")))
        assertNull(DownloadReceipt.parse(73, record("a\nb")))
        assertNull(DownloadReceipt.parse(73, record().replace("1750000123", Long.MAX_VALUE.toString())))
    }
}
