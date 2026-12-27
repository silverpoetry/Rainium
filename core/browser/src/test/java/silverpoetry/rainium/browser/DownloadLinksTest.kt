package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class DownloadLinksTest {
    @Test fun neverCopyRedirectTokensOrSessionDetails() {
        val link = "https://example.com/public.zip"
        val signed = "https://cdn.example.com/private?temporary=example"
        val usable = requireNotNull(DownloadLinks.resolve(link, signed, "https://example.com/"))
        assertEquals(link, usable.download?.value)
        assertFalse(usable.toString().contains("example"))
        assertFalse(DownloadLinks.needsConfirmation(usable.download!!, BrowsingMode.REGULAR))
        assertTrue(DownloadLinks.needsConfirmation(usable.download!!, BrowsingMode.PRIVATE))
        assertTrue(DownloadLinks.needsConfirmation(DownloadLinks.resolve(null, signed, null)!!.download!!, BrowsingMode.REGULAR))
    }
    @Test fun doNotTreatDocumentLinksAsPublicFiles() {
        for (value in listOf("https://a:b@example.com/a", "blob:https://example.com/id", "data:text/html,test",
            "file:///tmp/zip", "content://media/1", "javascript:void(0)", "http://host/\nX")) {
            assertNull(DownloadLinks.resolve(value, "https://cdn.example.com/secret", null))
        }
        val refer = requireNotNull(DownloadLinks.resolve("blob:test", null, "https://example.org/page"))
        assertNull(refer.download)
        assertEquals("https://example.org/page", refer.page?.value)
        assertNull(DownloadLinks.resolve("https://example.org/a", null, "https://example.org/a")?.page)
    }
}
