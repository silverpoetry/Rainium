package silverpoetry.rainium.address

import org.junit.Assert.*
import org.junit.Test

class WebAddressTest {
    @Test fun explicitSchemeAndPathArePreserved() {
        val raw = "hTtP://NAS.lan:8888/A%2fb?a=A+B%26a#Frag"
        val address = checkNotNull(WebAddress.parse(raw))
        assertEquals("http://nas.lan:8888/A%2fb?a=A+B%26a#Frag", address.value)
        assertEquals("http://nas.lan:8888", address.origin)
        assertFalse(address.toString().contains("nas"))
        assertEquals("http://router:80", WebAddress.parse("http://router/")?.origin)
        assertEquals("https://router:443", WebAddress.parse("https://router")?.origin)
        assertEquals("[::1]:9443", WebAddress.parse("https://[::1]:9443")?.authority)
        assertEquals("http://xn--fsqu00a.xn--0zwm56d/%E9%9B%A8", WebAddress.parse("http://例子.测试/雨")?.value)
    }

    @Test fun rejectsAmbiguousEndpointsBeforeDispatch() {
        for (host in listOf("localhost:0", "127.1", "127.0.0.1:65536", "127.0.0.1:", "user@host",
            "0177.0.0.1", "0x7f000001", "0:8080", "[::1]junk", "[fe80::1%25wlan0]", "a@b@c",
            "a\\b", "example.org:+1", "host:80:81", "[not-ip]", "foo..bar", "h\u202eost")) {
            assertNull(host, WebAddress.parse("http://$host/"))
        }
        assertNull(WebAddress.parse("javascript:alert(1234)"))
        assertNull(WebAddress.parse("https://good.com/%xy"))
    }

    @Test fun permissionPromptIsScopedToLocalServices() {
        for (host in listOf("nas", "my-box.local", "a.lan", "x.home.arpa", "10.0.1.1",
            "172.31.0.7", "192.168.42.7", "100.64.0.7", "169.254.0.1", "[fd00::7]", "[fe80::1]")) {
            assertTrue(host, checkNotNull(WebAddress.parse("https://$host:8888")).localNetwork)
        }
        for (host in listOf("localhost", "127.0.0.1", "[::1]", "12.168.3.7", "example.org",
            "192.168.0.1.example.org", "[2606:4700::1111]")) {
            assertFalse(host, checkNotNull(WebAddress.parse("https://$host/")).localNetwork)
        }
    }
}
