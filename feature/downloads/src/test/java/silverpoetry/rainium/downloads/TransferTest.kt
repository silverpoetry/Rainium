package silverpoetry.rainium.downloads

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.BrowsingMode
import silverpoetry.rainium.browser.DownloadPhase
import silverpoetry.rainium.browser.WebTransfer

class TransferTest {
    @Test fun pausedAndFailedReasonCodesAreNeverMixed() {
        val failed = TransferState.FAILED
        assertEquals(silverpoetry.rainium.browser.DownloadIssue.ACCOUNT, systemIssue(failed, 403))
        assertEquals(silverpoetry.rainium.browser.DownloadIssue.STORAGE_FULL,
            systemIssue(failed, android.app.DownloadManager.ERROR_INSUFFICIENT_SPACE))
        assertNull(systemIssue(TransferState.COMPLETE, 404))
        assertEquals(silverpoetry.rainium.browser.DownloadIssue.WAITING_WIFI,
            systemIssue(TransferState.PAUSED, android.app.DownloadManager.PAUSED_QUEUED_FOR_WIFI))
        assertNull(systemIssue(failed, android.app.DownloadManager.PAUSED_QUEUED_FOR_WIFI))
    }

    @Test fun labelKeepsExtensionAndFitsUnicodeNames() {
        assertEquals("invoice.exe", fileLabel("..\\folder/invoice\u202e.exe"))
        assertEquals("下载文件", fileLabel("../.."))
        val label = fileLabel("🌦文件".repeat(90) + ".apk")
        assertTrue(label.endsWith(".apk"))
        assertTrue(label.toByteArray().size <= 200)
        assertFalse(label.contains('\uFFFD'))
    }

    @Test fun progressHandlesUnknownSizesAndLateMetadata() {
        val task = WebTransfer("opaque", "private", 127, 0, 17, BrowsingMode.PRIVATE, DownloadPhase.RUNNING, false)
        assertNull(task.row().percent)
        assertFalse(task.row().finalizing)
        assertFalse(task.copy(total = 254).row().finalizing)
        assertTrue(task.copy(total = 127).row().finalizing)
        assertFalse(task.copy(total = 127, phase = DownloadPhase.PAUSED).row().finalizing)
        assertEquals(100, task.copy(total = 88).row().percent)
        assertEquals(50, task.copy(total = 254).row().percent)
        assertFalse(task.row().toString().contains("private"))
        assertEquals(TransferState.PAUSED, task.copy(phase = DownloadPhase.PAUSED).row().state)
    }
}
