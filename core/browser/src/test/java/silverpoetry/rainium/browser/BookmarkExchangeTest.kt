package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class BookmarkExchangeTest {
    private val saved = Bookmark("https://example.test/a", "A", "Work")
    private val local = SavedBookmark(7, 2, saved)
    private val other = TreeBookmark(83, saved)
    private val link = BookmarkPair(7, 2, 83, saved.url)
    private fun plan(row: SavedBookmark?, peer: TreeBookmark?, links: List<BookmarkPair> = listOf(link)) =
        BookmarkExchange.plan(listOfNotNull(row), listOfNotNull(peer), links)

    @Test fun firstUseAndConvergence() {
        assertEquals(saved, plan(local, null, emptyList()).toTree.single().value)
        assertEquals(other, plan(null, other, emptyList()).toLocal.single().peer)
        assertEquals(other, plan(local, other, emptyList()).toTree.single().current)
        assertEquals(BookmarkEdits(emptyList(), emptyList()), plan(local, other))
    }

    @Test fun editsMovesAndDeletionFlowBothWays() {
        val renamed = other.copy(value = saved.copy(title = "renamed", folder = "Moved"))
        assertEquals(renamed, plan(local, renamed).toLocal.single().peer)
        val edited = local.copy(revision = 3, value = saved.copy(url = "https://example.test/b"))
        assertEquals(edited.value, plan(edited, other).toTree.single().value)
        assertEquals(edited.value, plan(edited, null).toTree.single().value)
        assertNull(plan(local, null).toLocal.single().peer)
        assertNull(plan(null, other).toTree.single().value)
        assertEquals(BookmarkEdits(emptyList(), emptyList()), plan(null, null))
        assertTrue(plan(null, other.copy(value = edited.value)).toTree.isEmpty())
    }

    @Test fun concurrentUrlCollisionCannotOverwriteASecondBookmark() {
        val second = SavedBookmark(8, 1, saved.copy(url = "https://example.test/other", title = "Other"))
        val changed = other.copy(value = saved.copy(url = second.value.url))
        val edits = BookmarkExchange.plan(listOf(local, second), listOf(changed), listOf(link))
        assertTrue(edits.toLocal.isEmpty())
        val addition = edits.toTree.single()
        assertNull(addition.current)
        assertEquals(second.value, addition.value)
    }

    @Test fun invalidatedPairCannotDeleteDifferentDestination() {
        val replaced = other.copy(value = saved.copy(url = "https://example.test/new"))
        assertTrue(plan(null, replaced).toTree.isEmpty())
        assertTrue(plan(null, other, emptyList()).toTree.isEmpty())
    }

    @Test fun unsupportedUrlChangeIsNotADeletion() {
        val edits = BookmarkExchange.plan(listOf(local), emptyList(), listOf(link), setOf(other.node))
        assertTrue(edits.toLocal.isEmpty())
        assertTrue(edits.toTree.isEmpty())
    }

    @Test fun duplicateChildrenStayInNativeTree() {
        val duplicate = other.copy(node = 90, value = saved.copy(folder = "Mirror"))
        val both = listOf(other, duplicate)
        assertTrue(BookmarkExchange.plan(listOf(local), both, listOf(link)).toLocal.isEmpty())
        assertEquals(duplicate, plan(local, duplicate).toLocal.single().peer)
        val deletion = BookmarkExchange.plan(emptyList(), both, listOf(link))
        assertEquals(other, deletion.toTree.single().current)
        assertEquals(duplicate, deletion.toLocal.single().peer)
    }
}
