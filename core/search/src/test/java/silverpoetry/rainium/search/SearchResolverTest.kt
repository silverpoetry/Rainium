package silverpoetry.rainium.search

import org.junit.Assert.*
import org.junit.Test

class SearchResolverTest {
    private val catalog = SearchCatalog(global = "bing", home = "baidu")
    private fun resolve(text: String) = SearchResolver.resolve(text, InputSource.ADDRESS_BAR, catalog)

    @Test fun keepLocalTargetsAndPreserveEscapedParameters() {
        for ((text, expected) in mapOf(
            "192.168.42.2:8080/a?token=a%2Bb&n=1#tab" to "https://192.168.42.2:8080/a?token=a%2Bb&n=1#tab",
            "HTTP://NAS:8080/" to "http://nas:8080/",
            "localhost:3000" to "https://localhost:3000",
            "[::1]:8080/a" to "https://[::1]:8080/a",
            "//Example.org/a b" to "https://example.org/a%20b",
            "例子.测试/雨" to "https://xn--fsqu00a.xn--0zwm56d/%E9%9B%A8",
        )) assertEquals(text, Destination.Web(expected), resolve(text))
    }

    @Test fun doNotForwardMalformedUrlsOrCredentialsToSearch() {
        for (text in listOf("https://u:pw@host/", "u@host.org", "localhost:99999", "javascript:alert(1)",
            "file:///data/a", "https:///", "http://bad host/", "http://example.org/%zz", "999.1.1.1",
            "example.org:bad", "mailto:x@y.org", "https://host:0", "/data/private")) {
            assertEquals(text, Destination.Error.INVALID_ADDRESS, resolve(text))
        }
    }

    @Test fun sourceAndOneTimeOverrideDoNotChangeSettings() {
        val q = "雨 +&%"
        val home = SearchResolver.resolve(q, InputSource.HOME, catalog) as Destination.Query
        assertEquals("https://www.baidu.com/s?wd=%E9%9B%A8%20%2B%26%25", home.url)
        val one = SearchResolver.resolve(q, InputSource.HOME, catalog, "google") as Destination.Query
        assertEquals("google", one.engine.id)
        assertEquals("bing", (resolve(q) as Destination.Query).engine.id)
        assertEquals("baidu", catalog.home)
        assertEquals(Destination.Error.UNAVAILABLE_ENGINE, SearchResolver.resolve(q, InputSource.POPUP, catalog, "gone"))
    }

    @Test fun handleOrdinaryQueries() {
        for (text in listOf("Android 17.0", "天气", "C++", "a/b", "1 + 1", "你好，世界。")) {
            assertTrue(text, resolve(text) is Destination.Query)
        }
        assertEquals(Destination.Error.EMPTY, resolve("  "))
        assertEquals(Destination.Error.TOO_LONG, resolve("a".repeat(8193)))
    }
}
