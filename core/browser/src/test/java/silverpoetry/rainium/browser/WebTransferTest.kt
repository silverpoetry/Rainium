package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.DownloadCommand.*

class WebTransferTest {
    @Test fun rejectionKeepsPartialBytesAndDoesNotMeanTheFileWasDeleted() {
        val paused = WebTransfer("sample", "test.zip", 9_800_000_000, 10_000_000_000, 10,
            BrowsingMode.REGULAR, DownloadPhase.PAUSED, true)
        val rejected = paused.resumeRejected()
        assertEquals(paused.received, rejected.received)
        assertEquals(paused.total, rejected.total)
        assertEquals(paused.id, rejected.id)
        assertEquals(DownloadIssue.RESUME_FAILED, rejected.issue)
        assertEquals(listOf(FORGET), DownloadCommand.entries.filter(rejected::permits))
    }

    @Test fun actionsAreDerivedFromTheLatestState() {
        val task = WebTransfer("id", "example.bin", 50, 100, 10, BrowsingMode.REGULAR, DownloadPhase.RUNNING, false)
        val paused = task.copy(phase = DownloadPhase.PAUSED, canResume = true)
        val failed = task.copy(phase = DownloadPhase.INTERRUPTED)
        fun choices(row: WebTransfer) = DownloadCommand.entries.filter(row::permits)
        assertEquals(listOf(PAUSE, CANCEL), choices(task))
        assertEquals(listOf(RESUME, CANCEL), choices(paused))
        assertEquals(listOf(FORGET), choices(failed))
        assertEquals(listOf(RESUME, FORGET), choices(failed.copy(canResume = true)))
        assertFalse(task.toString().contains("example"))
    }
}
