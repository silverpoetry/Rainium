package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.BrowserCommand.*

class BookmarksTest {
    private val regular = TabInfo(TabId(), BrowsingMode.REGULAR)
    private val page = WindowState(selected = regular, address = "https://example.org/a?x=A#p", title = "  标题\n  ")

    @Test fun onlyCommittedRegularWebPagesAreEligible() {
        val privatePage = page.copy(selected = TabInfo(TabId(), BrowsingMode.PRIVATE))
        listOf(privatePage, page.copy(selected = null), page.copy(loading = true), page.copy(home = true),
            page.copy(failure = PageFailure.RELOADABLE), page.copy(address = "https://user:pass@example.org/"),
            page.copy(address = "file:///test"), page.copy(address = "javascript:void(0)"),
            page.copy(address = page.address + "a".repeat(8192))).forEach {
            assertNull(Bookmark.fromPage(it))
            assertFalse(CommandContext(it, NavigationPolicy.HTTPS, true, true).enabled(SAVE_BOOKMARK))
        }
        assertFalse(CommandContext(privatePage, NavigationPolicy.HTTPS, true, true).enabled(BOOKMARKS))
    }

    @Test fun exactDestinationAndFallbackTitle() {
        assertEquals(Bookmark(page.address, "标题"), Bookmark.fromPage(page))
        assertEquals("example.org", Bookmark.fromPage(page.copy(title = " "))?.title)
        assertFalse(Bookmark.valid(page.address, " ", ""))
        assertFalse(Bookmark.valid(page.address, "标题", "分类\tA"))
        assertFalse(Bookmark.valid(page.address, "标题", "A".repeat(129)))
    }

    @Test fun commandsRespectStoreAndPageAvailability() {
        val home = CommandContext(page.copy(home = true), NavigationPolicy.HTTPS, true, true)
        assertTrue(home.enabled(BOOKMARKS))
        assertFalse(home.enabled(SAVE_BOOKMARK))
        assertFalse(CommandContext(page, NavigationPolicy.HTTPS, true).enabled(BOOKMARKS))
        assertTrue(CommandContext(page, NavigationPolicy.HTTPS, true, true).enabled(SAVE_BOOKMARK))
        val pinned = MenuPins().toggle(BOOKMARKS)
        assertFalse(BOOKMARKS in pinned.items)
        assertTrue(SAVE_BOOKMARK in pinned.items)
    }
}
