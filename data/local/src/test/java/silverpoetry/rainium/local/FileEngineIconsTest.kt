package silverpoetry.rainium.local

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import silverpoetry.rainium.search.*

class FileEngineIconsTest {
    @get:Rule val folder = TemporaryFolder()
    private val icons get() = FileEngineIcons(folder.root)
    private val catalog = SearchCatalog().put(null, "资料", "https://example.org/find?q=%s")
    private val item = catalog.engines.last()
    private val bytes = byteArrayOf(1, 2, 3)

    @Test fun renameReorderAndSameOriginKeepIcon() {
        icons.replace(item, bytes)
        val edited = catalog.move(item.id, 0).put(item.id, "文档", "https://EXAMPLE.org:443/search/%s")
        icons.retain(edited)
        assertArrayEquals(bytes, icons.read(edited.engines.first()))
        icons.replace(item, byteArrayOf(4))
        assertArrayEquals(byteArrayOf(4), icons.read(item))
        icons.replace(item, null)
        assertNull(icons.read(item))
    }

    @Test fun isolateEngineSchemeHostAndPort() {
        icons.replace(item, bytes)
        val other = catalog.put(null, "另一个", "https://example.org/?q=%s").engines.last()
        assertNull(icons.read(other))
        for (origin in listOf("http://example.org", "https://example.net", "https://example.org:8443")) {
            assertNull(icons.read(item.copy(template = origin + "/%s")))
        }
        icons.retain(catalog.put(item.id, "新站", "https://example.net/%s"))
        assertNull(icons.read(item))
    }

    @Test fun invalidWriteLeavesExistingFileAndRemovalCleansIt() {
        icons.replace(item, bytes)
        assertThrows(IllegalArgumentException::class.java) { icons.replace(item, ByteArray(150000)) }
        assertThrows(IllegalArgumentException::class.java) { icons.replace(Engine.defaults.first(), bytes) }
        assertArrayEquals(bytes, icons.read(item))
        icons.retain(catalog.remove(item.id))
        assertNull(icons.read(item))
    }
}
