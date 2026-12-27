package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class EdgeProductTest {
    private val id = "amkbmndfnliijdhojkpoglbnaaahippg"
    private val listing = "https://microsoftedge.microsoft.com/addons/detail/immersive-translate/$id"
    private val host = "msedgeextensions.sf.tlu.dl.delivery.mp.microsoft.com"

    @Test fun onlyExplicitEdgeDetailProducesRequests() {
        val product = requireNotNull(EdgeProduct.fromPage("$listing?unrelated=secret"))
        assertEquals(id, product.id)
        assertEquals("https://microsoftedge.microsoft.com/addons/detail/$id", product.canonicalListingUrl)
        assertTrue(product.request("1.2.3.4").rawQuery.contains("&prodversion=1.2.3.4&"))
        for (invalid in listOf("", "1.2", "1.2.3.4&extra=1", "1.2.3.4#host")) {
            assertThrows(IllegalArgumentException::class.java) { product.request(invalid) }
        }
        assertFalse(product.request("1.2.3.4").toString().contains("secret"))
        assertTrue(product.request("1.2.3.4").toString().contains("id%3D$id%26"))
        assertNull(EdgeProduct.fromPage(listing.replace("https:", "http:")))
        assertNull(EdgeProduct.fromPage(listing.replace("/addons/detail", "/addons/search")))
        assertNull(EdgeProduct.fromPage(listing.replace("microsoft.com", "microsoft.com.example")))
        assertNull(EdgeProduct.fromPage(listing.dropLast(1)))
        assertNull(EdgeProduct.fromPage("https://chromewebstore.google.com/detail/example/$id"))
    }

    @Test fun transportPreservesRawSignatureAndNeverFollowsCleartext() {
        val product = requireNotNull(EdgeProduct.fromPage(listing))
        val expected = "https://$host/data%2Fvalue?example=a%2Bb%3D"
        assertEquals(expected, EdgeProduct.next(product.request("1.2.3.4"), expected.replace("https:", "http:")
            .replace(".sf.", ".f.")).toString())
        assertEquals(expected, EdgeProduct.next(product.request("1.2.3.4"), expected).toString())
        for (invalid in listOf("https://unknown.example/x", "https://$host:8443/path", "http://edge.microsoft.com/test",
            "https://$host.evil.example/a", "file:///test", "https://user@$host/test", "https://$host/test#fragment",
            "https://$host\\@somewhere.invalid/test", "https://$host/test\r\nHost: other", "https://edge.microsoft.com/some-page")) {
            assertNull(EdgeProduct.next(product.request("1.2.3.4"), invalid))
        }
    }
}
