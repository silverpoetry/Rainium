package silverpoetry.rainium.search

import org.junit.Assert.*
import org.junit.Test

class SearchTermsTest {
    private val catalog = SearchCatalog().put(null, "资料", "https://docs.example.org/q/%s?lang=zh")

    @Test fun restoreEscapedTermsAndKeepEngine() {
        for (engine in catalog.engines) {
            val original = "中文 / C++ & a=b?#% + 🍵"
            val terms = checkNotNull(catalog.termsFor(engine.search(original)))
            assertEquals(original, terms.query)
            assertEquals(engine.id, terms.engine.id)
        }
        assertEquals("a b+c", catalog.termsFor("https://cn.bing.com/search?form=1&q=a+b%2Bc")?.query)
    }

    @Test fun historyFilterCoversCustomAndRedirectedSearchesButNotOrdinaryDocuments() {
        for (engine in catalog.engines) assertTrue(catalog.isResultPage(engine.search("中文 / C++") + "#top"))
        assertTrue(catalog.isResultPage("https://cn.bing.com/search?form=x&q=book&q=b"))
        assertTrue(catalog.isResultPage("https://m.baidu.com/s?word=test"))
        assertTrue(catalog.isResultPage("https://docs.example.org/q/test?lang=zh&from=x"))
        assertFalse(catalog.isResultPage("https://bing.com.attacker.test/search?q=test"))
        assertFalse(catalog.isResultPage("https://www.bing.com/news?q=test"))
        assertFalse(catalog.isResultPage("https://example.org/?q=test"))
        assertFalse(catalog.isResultPage("about:blank"))
    }

    @Test fun matchOnlyAnIdenticalQueryAtTheSameEngine() {
        val url = "https://cn.bing.com/search?q=cat"
        assertTrue(catalog.sameSearch(url, "$url&form=abc"))
        assertFalse(catalog.sameSearch(url, url + "s"))
        assertFalse(catalog.sameSearch(url, "https://www.google.com/search?q=cat"))
        assertFalse(catalog.sameSearch("https://example.org/", "https://example.org/"))
    }

    @Test fun ignoreLookalikesAmbiguityAndInvalidText() {
        for (address in listOf("https://cn.bing.com.evil.example/search?q=abc",
            "https://www.google.com:444/search?q=test", "https://www.google.com/search?q=a&q=b",
            "https://www.google.com/search?q=%0A", "https://www.baidu.com/s?wd=%FF",
            "https://www.google.com/other?q=x", "https://docs.example.org/q/x/y?lang=zh",
            "https://docs.example.org/q/x?lang=zh&key=y", "https://example.org/?q=abc")) {
            assertNull(address, catalog.termsFor(address))
        }
    }
}
