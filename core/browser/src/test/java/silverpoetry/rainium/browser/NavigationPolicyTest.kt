package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class NavigationPolicyTest {
    @Test fun onlineRequiresHttpsAndValidAuthority() {
        assertTrue(NavigationPolicy.HTTPS.accepts("https://example.org:8443/path?q=a"))
        for (address in listOf("http://example.org/", "https://u@host/", "file:///data/", "javascript:1",
            "https://host:65536/", "https://host:0", "https://host:", "https:invalid")) {
            assertFalse(address, NavigationPolicy.HTTPS.accepts(address))
        }
    }

    @Test fun loopbackRequiresLiteralHostAndNonPrivilegedPort() {
        val valid = "http://127.0.0.1:8080/a"
        assertFalse(NavigationPolicy.OFFLINE.accepts(valid))
        assertTrue(NavigationPolicy.LOOPBACK.accepts(valid))
        for (invalid in listOf("http://127.0.0.1:80/", "http://127.0.0.1.example.org:8080/",
            "http://user@127.0.0.1:8080/", "http://localhost:9000/", "file:///data/", "javascript:alert(1)")) {
            assertFalse(invalid, NavigationPolicy.LOOPBACK.accepts(invalid))
        }
    }
}
