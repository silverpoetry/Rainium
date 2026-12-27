package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class SiteKeyTest {
    private val regular = TabInfo(TabId(), BrowsingMode.REGULAR)
    private fun key(url: String, tab: TabInfo = regular) = SiteKey.from(tab, url, NavigationPolicy.HTTPS)

    @Test fun originExcludesPathsQueriesCredentialsAndFragments() {
        assertEquals("https://example.org:443", key("https://EXAMPLE.ORG/a?secret=test#id")?.origin)
        assertEquals(key("https://example.org"), key("https://example.org:443/other"))
        assertNull(key("https://name:password@example.org/"))
        assertNull(key("file:///data/home"))
        assertNull(key("https://[*.]example.org/"))
        assertNull(key("http://127.0.0.1:8080/"))
    }

    @Test fun portsProfilesAndTabsAreDistinct() {
        val url = "https://example.org/"
        assertNotEquals(key(url), key("https://example.org:8443"))
        assertNotEquals(key(url), key("https://other.example.org/"))
        assertNotEquals(key(url), key(url, TabInfo(TabId(), BrowsingMode.REGULAR)))
        assertNotEquals(key(url), key(url, regular.copy(mode = BrowsingMode.PRIVATE)))
        assertNull(SiteKey.from(null, url, NavigationPolicy.HTTPS))
        assertEquals("http://127.0.0.1:2345",
            SiteKey.from(regular, "http://127.0.0.1:2345/page", NavigationPolicy.LOOPBACK)?.origin)
    }
}
