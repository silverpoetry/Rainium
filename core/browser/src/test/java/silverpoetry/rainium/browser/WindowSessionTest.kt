package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.HomeHistory.Position

class WindowSessionTest {
    private val home = WindowSession.Tab(Position.EMPTY, "", byteArrayOf())
    private val page = WindowSession.Tab(Position.PAGE, "页面", byteArrayOf(7, 3))
    private val format = SnapshotFormat("synthetic-engine/state-2")
    private fun encoded() = WindowSession(listOf(home, page), 1).encode(format)

    @Test fun versionOneWireFormatIsUnchangedAndRejectsOtherEngines() {
        val bytes = encoded()
        val checksum = bytes.take(32).joinToString("") { "%02x".format(it) }
        assertEquals("ee4aedddbb31f303e1b22fa832b42a26d31bb14a67664b2e73e7d9d62de6dab6", checksum)
        assertThrows(IllegalArgumentException::class.java) {
            WindowSession.decode(bytes, SnapshotFormat("another/state-2"))
        }
    }

    @Test fun versionTwoPinnedPrefixIsCheckedAndDoesNotMutateOtherTabs() {
        val pinned = WindowSession(listOf(page, home), 1, pinnedCount = 1)
        val copy = WindowSession.decode(pinned.encode(format), format)
        assertEquals(1, copy.pinnedCount)
        assertEquals(listOf(page.title, home.title), copy.tabs.map { it.title })
        assertThrows(IllegalArgumentException::class.java) { WindowSession(listOf(page), 0, 2) }
        assertEquals(0, WindowSession.decode(encoded(), format).pinnedCount)
    }

    @Test fun orderSelectionAndHistorySurvive() {
        val saved = WindowSession.decode(encoded(), format)
        assertEquals(1, saved.selected)
        assertEquals(listOf(Position.EMPTY, Position.PAGE), saved.tabs.map { it.position })
        assertEquals(page.title, saved.tabs.last().title)
        assertArrayEquals(page.state, saved.tabs.last().state)
    }

    @Test fun corruptOrPartialSessionRejected() {
        val bytes = encoded()
        assertThrows(IllegalArgumentException::class.java) { WindowSession.decode(bytes.dropLast(1).toByteArray(), format) }
        bytes[bytes.lastIndex] = 0
        assertThrows(IllegalArgumentException::class.java) { WindowSession.decode(bytes, format) }
    }

    @Test fun streamedFileHandlesFragmentedReadsAndTruncationWithoutClosingTheOwner() {
        val file = java.io.ByteArrayOutputStream()
        val out = object : java.io.FilterOutputStream(file) {
            override fun close() { fail("Session does not own the file") }
        }
        val example = WindowSession(listOf(home, page), 1, pinnedCount = 1)
        example.writeTo(out, format)
        val data = file.toByteArray()
        val fragmented = object : java.io.ByteArrayInputStream(data) {
            override fun available() = 0
            override fun read(dst: ByteArray, off: Int, len: Int) = super.read(dst, off, minOf(2, len))
        }
        assertTrue(example.sameContents(WindowSession.readFrom(fragmented, format)))
        for (length in data.indices) {
            assertThrows(IllegalArgumentException::class.java) {
                WindowSession.readFrom(data.inputStream(0, length), format)
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            WindowSession.readFrom((data + 1.toByte()).inputStream(), format)
        }
    }

    @Test fun largeSnapshotsAreStreamedWithoutWritingACombinedProfileBuffer() {
        val data = ByteArray(WindowSession.MAX_TAB) { it.toByte() }
        val tabs = List(12) { WindowSession.Tab(Position.PAGE, "page-$it", data) }
        var largest = 0
        var total = 0
        WindowSession(tabs, 5, 3).writeTo(object : java.io.OutputStream() {
            override fun write(b: Int) { total++ }
            override fun write(b: ByteArray, off: Int, len: Int) {
                largest = maxOf(largest, len)
                total += len
            }
        }, format)
        assertTrue(total in (WindowSession.MAX_HISTORY + 1)..WindowSession.MAX_FILE)
        assertTrue(largest <= WindowSession.MAX_TAB)
    }

    @Test fun rejectUnrestorableState() {
        assertThrows(IllegalArgumentException::class.java) { WindowSession(listOf(home), 1) }
        assertThrows(IllegalArgumentException::class.java) { WindowSession.Tab(Position.PAGE, "", byteArrayOf()) }
        assertThrows(IllegalArgumentException::class.java) { WindowSession.Tab(Position.EMPTY, "", page.state) }
        assertThrows(IllegalArgumentException::class.java) { WindowSession(List(257) { home }, 0) }
    }

    @Test fun restoreDoesNotActivateBackgroundTabs() {
        val shown = mutableListOf<String>()
        class Page(val name: String) : AutoCloseable { override fun close() {} }
        val store = TabStore({ Page(it.name) }) { p, active -> if (active) shown.add(p.name) }
        store.restoreRegular(Page("a"))
        val b = store.restoreRegular(Page("b"))
        assertTrue(shown.isEmpty())
        store.select(b)
        assertEquals(listOf("b"), shown)
        assertEquals(BrowsingMode.REGULAR, store.selected?.mode)
        store.close()
    }
}
