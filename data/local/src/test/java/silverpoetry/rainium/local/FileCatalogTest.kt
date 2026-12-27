package silverpoetry.rainium.local

import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import silverpoetry.rainium.search.SearchCatalog

class FileCatalogTest {
    @get:Rule val folder = TemporaryFolder()
    private val store get() = FileCatalog(folder.root)
    private val custom = SearchCatalog().put(null, "资料", "https://example.org/find/%s")
    private val id = custom.engines.last().id
    private val saved = custom.move(id, 0).copy(home = id, global = "bing", onlineSuggestions = true)

    @Test fun reloadIndependentSelections() {
        assertEquals(SearchCatalog(), store.read())
        store.write(saved)
        File(folder.root, "search123.tmp").writeText("partial")
        assertEquals(saved, store.read())
    }

    @Test fun recoverLastGoodSnapshotOnCorruption() {
        store.write(saved)
        store.write(custom)
        File(folder.root, "search.bin").appendText("corrupt")
        assertEquals(saved.copy(onlineSuggestions = false), store.read())
        store.write(custom)
        assertEquals(custom, store.read())
    }

    @Test fun oldPreferenceCannotEnableNetworkRequests() {
        store.write(saved)
        val file = File(folder.root, "search.bin")
        val bytes = file.readBytes()
        val buffer = java.nio.ByteBuffer.wrap(bytes)
        buffer.putInt(0, 1)
        val crc = java.util.zip.CRC32().apply { update(bytes, 0, bytes.size - 8) }
        buffer.putLong(bytes.size - 8, crc.value)
        file.writeBytes(bytes)
        assertEquals(saved.copy(onlineSuggestions = false), store.read())
    }

    @Test fun doNotSilentlyResetCorruptFiles() {
        val file = File(folder.root, "search.bin")
        file.writeText("bad")
        assertThrows(IOException::class.java) { store.read() }
        assertEquals("bad", file.readText())
    }
}
