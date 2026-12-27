package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class IconOriginTest {
    @Test fun canonicalKeyKeepsNoPageData() {
        val key = IconOrigin.from("https://SITE.example:443/a?secret=test#id")
        assertEquals("https://site.example:443", key?.value)
        assertEquals(key, IconOrigin.from("https://site.example/"))
        assertNotEquals(key, IconOrigin.from("https://site.example:8443/"))
        assertNotEquals(key, IconOrigin.from("https://other.site.example/"))
    }

    @Test fun noUntrustedKeys() {
        listOf("", "file:///test", "http://example.org:0", "https://user:pass@site.example", "data:test",
            "javascript:alert(1)", "https://site.example:65536").forEach { assertNull(IconOrigin.from(it)) }
        assertNull(IconOrigin.from("http://127.0.0.1:8080/a", NavigationPolicy.HTTPS))
        assertEquals("http://example.org:80", IconOrigin.from("http://example.org/a")?.value)
        assertNotEquals(IconOrigin.from("http://example.org"), IconOrigin.from("https://example.org"))
        assertNotNull(IconOrigin.from("http://127.0.0.1:8080/a", NavigationPolicy.LOOPBACK))
    }
}
