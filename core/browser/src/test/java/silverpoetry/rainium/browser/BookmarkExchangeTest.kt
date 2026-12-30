package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class BookmarkExchangeTest {
    private val saved = Bookmark("https://example.test/a", "A", "Work")
    private val local = SavedBookmark(7, 2, saved)
    private val other = TreeBookmark(83, saved)
    private val link = BookmarkPair(7, 2, 83, saved.url)
    private fun plan(row: SavedBookmark?, peer: TreeBookmark?, links: List<BookmarkPair> = listOf(link)) =
        BookmarkExchange.plan(listOfNotNull(row), listOfNotNull(peer), links, observed = setOf(link.node))

    @Test fun missingNativeFileOnStartupRebuildsAllRowsInsteadOfDeletingThem() {
        val rows = (1L..80L).map { SavedBookmark(it, 1, saved.copy(url = "https://example.test/$it")) }
        val pairs = rows.map { BookmarkPair(it.id, 1, 200 + it.id, it.value.url) }
        val first = BookmarkExchange.plan(rows, emptyList(), pairs)
        assertTrue(first.toLocal.isEmpty())
        assertEquals(rows.map { it.value }, first.toTree.map { it.value })
        val page = rows.take(32).map { TreeBookmark(200 + it.id, it.value) }
        val next = BookmarkExchange.plan(rows, page, pairs, observed = page.map { it.node }.toSet())
        assertTrue(next.toLocal.isEmpty())
        assertEquals(rows.drop(32).map { it.value }, next.toTree.map { it.value })
    }

    @Test fun startupDoesNotOverwriteAUrlWhenNodeIdsAreReused() {
        val replacement = other.copy(value = saved.copy(url = "https://example.test/new"))
        val edits = BookmarkExchange.plan(listOf(local), listOf(replacement), listOf(link))
        assertEquals(saved, edits.toTree.single().value)
        assertNull(edits.toTree.single().current)
        assertEquals(LocalWrite(null, replacement), edits.toLocal.single())
    }

    @Test fun startupRelinksMovedNodeByUrlWithoutDuplicatingOrLosingLocalFolders() {
        val moved = other.copy(node = 94, value = saved.copy(folder = "New"))
        val edits = BookmarkExchange.plan(listOf(local), listOf(moved), listOf(link))
        assertEquals(TreeWrite(local.id, local.revision, moved, saved), edits.toTree.single())
        assertTrue(edits.toLocal.isEmpty())
    }

    @Test fun observedDeletionNeverSweepsAnUnobservedSibling() {
        val sibling = local.copy(id = 9, value = saved.copy(url = "https://example.test/b"))
        val pairs = listOf(link, BookmarkPair(9, sibling.revision, 85, sibling.value.url))
        val edits = BookmarkExchange.plan(listOf(local, sibling), emptyList(), pairs, observed = setOf(link.node))
        assertEquals(listOf(LocalWrite(local, null)), edits.toLocal)
        assertEquals(sibling.value, edits.toTree.single().value)
    }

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
        val edits = BookmarkExchange.plan(listOf(local, second), listOf(changed), listOf(link), observed = setOf(link.node))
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
