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

    @Test fun publishedFileDoesNotDependOnSystemOrLegacyQueries() {
        val selected = TransferSelection(listOf(file))
        val keys = selected.verifiedKeys({ error("unexpected system query") }, { ids ->
            assertEquals(listOf(42L), ids)
            listOf(file)
        }, { error("unexpected legacy query") })
        assertEquals(setOf(file.key), keys)
    }

    @Test fun aFailedProviderCannotBlockOrAuthorizeOtherRowsWithTheSameId() {
        val old = file.copy(key = TransferKey.Previous(42))
        val selected = TransferSelection(listOf(job, file, old))
        assertEquals(setOf(file.key, old.key), selected.verifiedKeys(
            { throw SecurityException() }, { listOf(file) }, { listOf(old) }))
        assertEquals(setOf(job.key), selected.verifiedKeys(
            { ids -> assertEquals(listOf(42L), ids); listOf(job.copy(done = 70)) },
            { throw IllegalStateException() }, { emptyList() }))
        assertEquals(emptySet<TransferKey>(), selected.verifiedKeys(
            { listOf(job.copy(state = TransferState.COMPLETE)) },
            { listOf(file.copy(length = 300)) }, { listOf(old.copy(name = "other")) }))
    }

    @Test fun selectionIsBoundedAndCancellationIsNeverTreatedAsProviderFailure() {
        val files = (1L..300L).map { file.copy(key = TransferKey.Published(it)) }
        val selected = TransferSelection(files)
        val seen = mutableListOf<Long>()
        val keys = selected.verifiedKeys({ error("unexpected system query") }, { ids ->
            assertTrue(ids.size in 1..128)
            seen.addAll(ids)
            ids.map { files[it.toInt() - 1] }
        }, { error("unexpected legacy query") })
        assertEquals(files.size, keys.size)
        assertEquals((1L..300L).toList(), seen)
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            selected.verifiedKeys({ emptyList() }, { throw java.util.concurrent.CancellationException() }, { emptyList() })
        }
    }
}
