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
