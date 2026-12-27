package silverpoetry.rainium.downloads

import org.junit.Assert.*
import org.junit.Test

class TransferSelectionTest {
    private val job = Transfer(TransferKey.SystemJob(42), "example.zip", TransferState.RUNNING, 1, 200, 19)
    private val file = job.copy(key = TransferKey.Published(42), state = TransferState.COMPLETE)
    private val interrupted = job.copy(key = TransferKey.Browser("sample"), state = TransferState.FAILED)

    @Test fun cancelNeverDeletesACompletedTask() {
        assertTrue(job.matchesForRemoval(job.copy(done = 75, modifiedMillis = 80)))
        assertFalse(job.matchesForRemoval(job.copy(done = 200, state = TransferState.COMPLETE)))
        assertFalse(interrupted.matchesForRemoval(interrupted.copy(state = TransferState.RUNNING)))
        assertFalse(file.matchesForRemoval(file.copy(modifiedMillis = 21)))
        assertFalse(file.matchesForRemoval(file.copy(length = 42)))
        assertFalse(file.matchesForRemoval(file.copy(name = "replaced.zip")))
    }

    @Test fun countsUseProviderIdentityAndDescribeWhatWillBeLost() {
        val selection = TransferSelection(listOf(job, file, interrupted))
        assertEquals(1, selection.active)
        assertEquals(1, selection.complete)
        assertEquals(1, selection.interrupted)
        assertThrows(IllegalArgumentException::class.java) { TransferSelection(emptyList()) }
        assertThrows(IllegalArgumentException::class.java) { TransferSelection(listOf(job, job.copy(done = 42))) }
    }
}
