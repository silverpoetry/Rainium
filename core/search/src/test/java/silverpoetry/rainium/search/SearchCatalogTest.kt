package silverpoetry.rainium.search

import org.junit.Assert.*
import org.junit.Test

class SearchCatalogTest {
    private val initial = SearchCatalog()
    private val template = "https://example.org/search?q=%s&lang=zh"
    private val custom = initial.put(null, "文档", template)
    private val id = custom.engines.last().id

    @Test fun encodeExactlyOnce() {
        assertEquals("https://example.org/search?q=%E9%9B%A8%20%2B%26%25%23%2F&lang=zh",
            custom.engines.last().search("雨 +&%#/"))
    }

    @Test fun rejectUnsafeAndAmbiguousTemplates() {
        for (invalid in listOf("javascript:alert(%s)", "https://%s.example.org/",
                "https://example.org/#%s", "https://user@example.org/?q=%s", template + "%s",
                "https://example.org/", "https://example.org:65536/%s", "https://%s.test/RAINIUM_SEARCH_QUERY")) {
            assertFalse(invalid, Engine.validTemplate(invalid))
        }
        assertTrue(Engine.validTemplate("http://127.0.0.1:8080/find/%s"))
    }

    @Test fun independentChoicesSurviveMoveAndEdit() {
        val catalog = custom.select(SearchScope.GLOBAL, "bing").select(SearchScope.HOME, id)
            .move(id, 0).put(id, "本地文档", template)
        assertEquals("本地文档", catalog.selected(SearchScope.HOME).name)
        assertEquals("bing", catalog.selected(SearchScope.GLOBAL).id)
        assertEquals("bing", catalog.remove(id).selected(SearchScope.HOME).id)
        assertEquals("google", catalog.copy(global = id).remove(id).global)
    }

    @Test fun enforceCatalogInvariants() {
        assertFalse(initial.onlineSuggestions)
        assertThrows(IllegalArgumentException::class.java) { custom.remove("google") }
        assertThrows(IllegalArgumentException::class.java) { custom.put(null, "GOOGLE", template + "x") }
        assertThrows(IllegalArgumentException::class.java) { custom.put(null, "重复", template) }
        assertThrows(IllegalArgumentException::class.java) { custom.copy(home = "missing") }
    }
}
