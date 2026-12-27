package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class BookmarkWindowTest {
    private fun saved(id: Long) = SavedBookmark(id, id, Bookmark("https://example.test/$id", "item $id"))
    private val first = BookmarkPage(listOf(saved(5), saved(4), saved(3)), true)

    @Test fun continuationContainsAnAnchorThatMustNotBeDisplayedTwice() {
        val page = first.appendIfCurrent(BookmarkPage(listOf(saved(3), saved(2), saved(1)), false))
        assertEquals(listOf(5L, 4L, 3L, 2L, 1L), page?.items?.map { it.id })
        assertEquals(false, page?.more)
        assertEquals(first.items, first.appendIfCurrent(BookmarkPage(listOf(saved(3)), false))?.items)
    }

    @Test fun unreadablePositionsRequireACompleteWindowSoPagingNeverRepeatsAnItem() {
        val next = BookmarkPage(listOf(saved(3), saved(2)), true)
        assertNull(first.copy(unreadable = 1).appendIfCurrent(next))
        assertNull(first.appendIfCurrent(next.copy(unreadable = 1)))
    }

    @Test fun concurrentChangesRequireFreshReadInsteadOfStaleKeys() {
        fun rejected(vararg entries: SavedBookmark) {
            assertNull(first.appendIfCurrent(BookmarkPage(entries.toList(), true)))
        }
        rejected()
        rejected(saved(4), saved(3))
        rejected(saved(2), saved(1))
        rejected(saved(3).copy(revision = 8), saved(2))
        rejected(saved(3), saved(5))
        rejected(saved(3), saved(2), saved(2))
    }
}
