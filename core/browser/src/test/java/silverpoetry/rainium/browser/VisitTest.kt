package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class VisitTest {
    @Test fun ordinaryWebPagesOnly() {
        assertNotNull(Visit.create("http://example.com/", BrowsingMode.REGULAR))
        assertNull(Visit.create("https://example.com/", BrowsingMode.PRIVATE))
        for (url in listOf("https://username:secret@host/", "about:blank", "data:text/html,test",
            "http://user@example.com/", "https://x/" + "a".repeat(8192))) {
            assertNull(Visit.create(url, BrowsingMode.REGULAR))
        }
    }

    @Test fun fragmentExcludedAndEachCommitHasOwnId() {
        val url = "https://example.com/search?q=rain#section"
        val visit = requireNotNull(Visit.create(url, BrowsingMode.REGULAR))
        assertEquals("https://example.com/search?q=rain", visit.url)
        assertEquals("example.com", visit.host)
        assertNotEquals(visit.id, Visit.create(url, BrowsingMode.REGULAR)?.id)
    }
}
