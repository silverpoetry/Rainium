package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.BrowsingMode.*

class TabStoreTest {
    private class Page : AutoCloseable {
        var visible = false
        var released = false
        override fun close() {
            check(!released && !visible)
            released = true
        }
    }

    private val pages = mutableListOf<Page>()
    private val tabs = TabStore({ Page().also(pages::add) }) { page, show ->
        check(!page.released)
        page.visible = show
        check(pages.count { it.visible } <= 1)
    }

    @Test fun structuralSnapshotsAreStableAcrossSelectionAndNeverMutateOnReorderOrRemoval() {
        val privateId = tabs.open(PRIVATE)
        val a = tabs.open(REGULAR)
        val b = tabs.open(REGULAR)
        val original = tabs.allTabs()
        val regular = tabs.tabs(REGULAR)
        val pins = tabs.pinnedIds
        tabs.select(a)
        tabs.beginNavigation()
        assertSame(original, tabs.allTabs())
        assertSame(regular, tabs.tabs(REGULAR))
        assertTrue(tabs.place(b, -1, pin = true))
        assertEquals(listOf(b, a, privateId), tabs.allTabs().map { it.id })
        assertEquals(setOf(b), tabs.pinnedIds)
        assertTrue(pins.isEmpty())
        assertTrue(tabs.remove(setOf(b, privateId)))
        assertEquals(listOf(a), tabs.allTabs().map { it.id })
        assertTrue(tabs.tabs(PRIVATE).isEmpty())
        assertTrue(tabs.pinnedIds.isEmpty())
        assertEquals(listOf(a, b, privateId), original.map { it.id })
        assertEquals(listOf(a, b), regular.map { it.id })
        tabs.close()
        assertTrue(tabs.allTabs().isEmpty())
    }

    @Test fun closeUsesNextThenPreviousAndNeverExposesAnotherProfile() {
        val privateId = tabs.open(PRIVATE)
        val a = tabs.open(REGULAR)
        val b = tabs.open(REGULAR)
        val c = tabs.open(REGULAR)
        tabs.select(b)
        tabs.remove(b)
        assertEquals(c, tabs.selected?.id)
        tabs.remove(c)
        assertEquals(a, tabs.selected?.id)
        tabs.remove(a)
        assertNull(tabs.current)
        assertEquals(1, tabs.size)
        assertTrue(tabs.select(privateId))
        assertSame(pages.first(), tabs.current)
    }

    @Test fun rejectLateCallbacksAfterNavigationSwitchAndDisposal() {
        val a = tabs.open(REGULAR)
        val first = tabs.beginNavigation()
        val second = tabs.beginNavigation()
        assertFalse(tabs.accepts(first))
        assertTrue(tabs.accepts(second))
        val b = tabs.open(PRIVATE)
        tabs.select(a)
        assertFalse(tabs.accepts(second))
        val latest = tabs.beginNavigation()
        tabs.remove(b)
        assertTrue(tabs.accepts(latest))
        tabs.close()
        assertFalse(tabs.accepts(latest))
    }

    @Test fun childReturnsToOpenerRatherThanLastSibling() {
        val parent = tabs.open(PRIVATE)
        val page = checkNotNull(tabs.current)
        tabs.open(PRIVATE)
        tabs.select(parent)
        val child = Page()
        val id = checkNotNull(tabs.openChild(page, child, false))
        assertEquals(PRIVATE, tabs.selected?.mode)
        assertEquals(parent, tabs.liveOpener(id))
        assertTrue(tabs.closeChild(child))
        assertTrue(child.released)
        assertSame(page, tabs.current)
        assertFalse(tabs.closeChild(page))
        assertFalse(tabs.closeChild(child))
    }

    @Test fun hiddenSourceCannotOpenOrStealFocus() {
        val first = tabs.open(REGULAR)
        val source = checkNotNull(tabs.current)
        val second = tabs.open(PRIVATE)
        assertNull(tabs.openChild(source, Page(), false))
        assertEquals(second, tabs.selected?.id)
        tabs.select(first)
        val background = Page()
        val id = checkNotNull(tabs.openChild(source, background, true))
        assertFalse(background.visible)
        assertSame(source, tabs.current)
        tabs.remove(first)
        assertNull(tabs.liveOpener(id))
        assertTrue(tabs.closeChild(background))
        assertNull(tabs.current)
    }

    @Test fun releaseExactlyOnce() {
        val a = tabs.open(REGULAR)
        tabs.open(PRIVATE)
        assertTrue(tabs.remove(a))
        assertFalse(tabs.remove(a))
        assertFalse(tabs.select(a))
        tabs.close()
        tabs.close()
        assertTrue(pages.all { it.released })
        assertThrows(IllegalStateException::class.java) { tabs.open(REGULAR) }
    }
}
