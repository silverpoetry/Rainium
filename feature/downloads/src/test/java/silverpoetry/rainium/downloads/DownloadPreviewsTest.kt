package silverpoetry.rainium.downloads

import org.junit.Assert.*
import org.junit.Test

class DownloadPreviewsTest {
    private val saved = Transfer(TransferKey.Published(7), "sample.webp", TransferState.COMPLETE, 90, 90, 1)
    private fun Transfer.id() = previewKey(PreviewType.PHOTO, 126)

    @Test fun onlyLocalCompleteFilesWithContentAreRead() {
        assertNotNull(saved.id())
        assertNotNull(saved.copy(key = TransferKey.SystemJob(1)).id())
        assertNull(saved.copy(key = TransferKey.Browser("7")).id())
        assertNull(saved.copy(key = TransferKey.Previous(7), connected = true).id())
        assertNull(saved.copy(length = 0).id())
        assertNull(saved.previewKey(null, 126))
        TransferState.entries.filter { it != TransferState.COMPLETE }.forEach {
            assertNull(saved.copy(state = it).id())
        }
    }

    @Test fun fileRevisionIdentityAndPixelSizeInvalidateTheThumbnail() {
        val key = saved.id()
        assertNotEquals(key, saved.copy(length = 100).id())
        assertNotEquals(key, saved.copy(modifiedMillis = 2).id())
        assertNotEquals(key, saved.copy(name = "other.webp").id())
        assertNotEquals(key, saved.copy(key = TransferKey.SystemJob(7)).id())
        assertNotEquals(key, saved.previewKey(PreviewType.PHOTO, 256))
        assertEquals(384, saved.previewKey(PreviewType.PHOTO, 900)?.edge)
    }

    @Test fun boundDecodeSizeEvenForLongScreenshots() {
        assertEquals(168 to 126, previewBounds(4000, 3000, 126))
        assertEquals(38 to 378, previewBounds(1000, 10000, 126))
        assertEquals(32 to 24, previewBounds(32, 24, 126))
        assertTrue(runCatching { previewBounds(Int.MAX_VALUE, Int.MAX_VALUE, 126) }.isFailure)
        assertTrue(runCatching { previewBounds(0, 400, 126) }.isFailure)
    }
}
