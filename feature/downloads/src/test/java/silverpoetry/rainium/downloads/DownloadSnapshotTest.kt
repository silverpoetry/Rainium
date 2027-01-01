package silverpoetry.rainium.downloads

import org.junit.Assert.*
import org.junit.Test

class DownloadSnapshotTest {
    private val task = Transfer(TransferKey.Browser("test"), "a", TransferState.RUNNING, 9L, 9L, 5005)
    private val published = Transfer(TransferKey.Published(4), "a", TransferState.COMPLETE, 9L, 9L, 5000)

    @Test fun publicationFirstAndCallbackFirstHaveASingleOwner() {
        for (active in listOf(task, task.copy(mediaId = 4, name = "other"),
            task.copy(key = TransferKey.SystemJob(2), mediaId = 4, state = TransferState.COMPLETE))) {
            assertEquals(listOf(active), mergeDownloads(listOf(active), listOf(published)))
        }
        assertEquals(listOf(published), mergeDownloads(emptyList(), listOf(published)))
    }

    @Test fun similarNamesAreNeverAnIdentityForOlderOrAmbiguousFiles() {
        val old = published.copy(modifiedMillis = 3000)
        val second = published.copy(key = TransferKey.Published(5))
        for (files in listOf(listOf(old), listOf(published, second), listOf(published.copy(length = 10L)))) {
            assertEquals(listOf(task) + files, mergeDownloads(listOf(task), files))
        }
        val progress = task.copy(done = 5)
        assertEquals(listOf(progress, published), mergeDownloads(listOf(progress), listOf(published)))
        val distinct = task.copy(mediaId = 7)
        assertEquals(listOf(distinct, published), mergeDownloads(listOf(distinct), listOf(published)))
    }
}
