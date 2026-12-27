package silverpoetry.rainium.chromium

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.*
import java.lang.reflect.Proxy

class SourceTransfersTest {
    private val controls = mutableListOf<String>()
    private val mock = Proxy.newProxyInstance(SourceTabs::class.java.classLoader, arrayOf(SourceTabs::class.java)) {
        _, method, args ->
        check(method.name == "transfer")
        controls += args[0].toString()
        true
    } as SourceTabs
    private val transfers = SourceTransfers(mock)

    private fun update(id: String, phase: DownloadPhase?, privateMode: Boolean = false,
                       media: Long = 0, initial: Boolean = false) {
        transfers.update(id, "test.mp4", 100, 200, 1, privateMode, phase, true,
            DownloadLinks.resolve("https://example.org/a", null, null), media, 1, initial)
    }

    @Test fun noCrossProfileActionsOrPrivateNotices() {
        var row: WebTransfer? = null
        var regular = emptyList<WebTransfer>()
        var count = 0
        transfers.progress = { row = it }
        transfers.published = { count++ }
        val observer = transfers.watch(BrowsingMode.REGULAR) { regular = it }
        update("secret", DownloadPhase.RUNNING, true)
        assertNull(row)
        assertTrue(regular.isEmpty())
        assertFalse(transfers.control(BrowsingMode.REGULAR, "secret", DownloadCommand.CANCEL))
        update("secret", null, privateMode = true, media = 9999)
        assertEquals(0, count)
        update("regular", DownloadPhase.RUNNING)
        assertEquals(row, regular.single())
        assertFalse(transfers.control(BrowsingMode.REGULAR, "regular", DownloadCommand.RESUME))
        assertTrue(transfers.control(BrowsingMode.REGULAR, "regular", DownloadCommand.PAUSE))
        assertEquals(listOf("regular"), controls)
        observer.close()
        update("regular", null, media = 3)
        assertNull(row)
        assertEquals("regular", regular.single().id)
        assertEquals(1, count)
    }

    @Test fun snapshotAndRepeatedCompletionDoNotShowOldActions() {
        val notified = mutableListOf<Long>()
        transfers.published = { notified += it }
        update("old", null, media = 2, initial = true)
        update("old", null, media = 2)
        update("new", DownloadPhase.RUNNING)
        repeat(3) { update("new", null, media = 5) }
        assertEquals(listOf(5L), notified)
        fun saved(size: Long, mode: BrowsingMode): DownloadLinks? {
            var result: DownloadLinks? = null
            transfers.resolve(mode, TransferReference.Saved(5, size)) { result = it }
            return result
        }
        assertNotNull(saved(100, BrowsingMode.REGULAR))
        assertNull(saved(101, BrowsingMode.REGULAR))
        assertNull(saved(100, BrowsingMode.PRIVATE))
        transfers.removed("new")
        assertNull(saved(100, BrowsingMode.REGULAR))
    }

    @Test fun staleContentIsNotReplayed() {
        var notices = 0
        transfers.published = { notices++ }
        update("x", DownloadPhase.RUNNING)
        transfers.removed("x")
        assertFalse(transfers.control(BrowsingMode.REGULAR, "x", DownloadCommand.CANCEL))
        update("x", null, media = 3)
        assertEquals(0, notices)
        transfers.close()
    }
}
