package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.BrowsingMode.*
import silverpoetry.rainium.browser.HomeHistory.Position.*

class WindowCoordinatorTest {
    private class Disk : SessionRepository {
        lateinit var deliver: (WindowSession?) -> Unit
        val writes = mutableListOf<WindowSession?>()
        override fun read(deliver: (WindowSession?) -> Unit) { this.deliver = deliver }
        override fun write(session: WindowSession?) { writes.add(session) }
    }

    private class Page(val mode: BrowsingMode, var saved: WindowSession.Tab?) : WindowPage {
        override val history = HomeHistory(saved?.position ?: EMPTY)
        var opened = false
        var pinned = false
        override val resident get() = opened
        override fun suspendIfSafe(): Boolean {
            check(mode == REGULAR && opened)
            if (pinned) return false
            opened = false
            return true
        }
        override var canGoBack = false
        override var canGoForward = false
        override fun goBack(): Boolean {
            check(!history.onHome)
            if (!canGoBack) return false
            canGoBack = false
            canGoForward = true
            return true
        }
        override fun goForward() {
            check(!history.onHome && canGoForward)
            canGoForward = false
            canGoBack = true
        }
        override fun show(active: Boolean) { if (active) updateVisibility() }
        override fun updateVisibility() {
            if (!history.onHome) {
                opened = true
            }
        }
        override fun loadStartDocument() = error("Unexpected document load")
        override fun snapshot(): WindowSession.Tab? {
            check(mode == REGULAR)
            return saved
        }
        override fun close() = Unit
    }

    private val disk = Disk()
    private val window = WindowCoordinator(disk, ::Page)
    private fun page(title: String) = WindowSession.Tab(PAGE, title, byteArrayOf(1))

    @Test fun recentlyClosedIsBoundedRegularOnlyAndClearedWithHistory() {
        window.start {}
        disk.deliver(null)
        repeat(10) { index ->
            window.open(REGULAR)
            window.current!!.saved = page("tab$index")
            assertTrue(window.remove(window.selected!!.id))
        }
        window.open(PRIVATE)
        window.current!!.saved = page("private")
        assertTrue(window.remove(window.selected!!.id))
        assertEquals((9 downTo 2).map { "tab$it" }, window.recentlyClosed.map { it.title })
        assertTrue(window.reopen(window.recentlyClosed[1].key))
        assertEquals("tab8", window.current!!.saved!!.title)
        assertEquals(REGULAR, window.selected!!.mode)
        assertFalse(window.reopen(1000L))
        window.forgetClosed()
        assertFalse(window.reopen(window.recentlyClosed.firstOrNull()?.key ?: -1L))
        assertTrue(window.recentlyClosed.isEmpty())
    }

    private fun openLinkedPair(): Pair<TabId, TabId> {
        window.start {}
        disk.deliver(null)
        val parent = window.current!!
        val id = window.selected!!.id
        parent.saved = page("source")
        parent.history.visit()
        val child = Page(REGULAR, page("child"))
        return id to checkNotNull(window.openChild(parent, child, false))
    }

    @Test fun undoPinnedChildBeforeSourceKeepsOrderAndBackTargetWithFreshIds() {
        val (source, child) = openLinkedPair()
        assertTrue(window.pin(child, true))
        val batch = window.removeMany(setOf(source, child), replaceLast = true).undo!!
        assertTrue(window.reopen(batch.key))
        val order = window.allTabs().map { it.id }
        assertEquals(listOf("child", "source"), order.map { window.page(it)!!.saved!!.title })
        assertEquals(setOf(order[0]), window.pinnedIds)
        assertEquals(order[0], window.selected!!.id)
        assertFalse(window.select(source))
        assertFalse(window.select(child))
        assertEquals(order[1], window.opener(order[0]))
        assertEquals(1, window.snapshot { it.opened }.values.count { it })
        assertTrue(window.back())
        assertEquals(order[1], window.selected!!.id)
        assertNull(window.page(order[0]))
    }

    @Test fun undoSourceReconnectsSurvivingChildWithoutLinkingItToLookalike() {
        val (source, child) = openLinkedPair()
        val batch = window.removeMany(setOf(source)).undo!!
        assertNull(window.opener(child))
        window.open(REGULAR)
        window.current!!.saved = page("source")
        val unrelated = window.selected!!.id
        assertNull(window.opener(child))
        assertTrue(window.reopen(batch.key))
        val fresh = window.selected!!.id
        assertNotEquals(source, fresh)
        assertNotEquals(unrelated, fresh)
        assertEquals(fresh, window.opener(child))
        assertTrue(window.select(child))
        assertTrue(window.back())
        assertEquals(fresh, window.selected!!.id)
    }

    @Test fun separateUndoGroupsCanBeReopenedInEitherOrder() {
        var (source, child) = openLinkedPair()
        repeat(2) { pass ->
            val closedChild = window.removeMany(setOf(child)).undo!!
            val closedSource = window.removeMany(setOf(source), replaceLast = true).undo!!
            val first = if (pass == 0) closedChild else closedSource
            val last = if (pass == 0) closedSource else closedChild
            assertTrue(window.reopen(first.key))
            assertNull(window.opener(window.selected!!.id))
            assertTrue(window.reopen(last.key))
            assertNull(window.page(source))
            assertNull(window.page(child))
            val pages = window.allTabs().associate { window.page(it.id)!!.saved?.title to it.id }
            child = pages.getValue("child")
            source = pages.getValue("source")
            assertEquals(source, window.opener(child))
            assertTrue(window.select(child))
        }
    }

    @Test fun closingLastPrivateTabReturnsToLastRegularPage() {
        window.start {}
        disk.deliver(null)
        val first = window.selected!!.id
        window.open(REGULAR)
        val last = window.selected!!.id
        window.open(PRIVATE)
        val privateId = window.selected!!.id
        assertNull(window.removeMany(setOf(privateId), replaceLast = true).undo)
        assertEquals(last, window.selected!!.id)
        assertNotNull(window.page(first))
        assertNull(window.page(privateId))
    }

    @Test fun closeGroupRestoresOrderSelectionAndPinnedPrefixWithoutLeavingTheSpareHome() {
        window.start {}
        disk.deliver(null)
        val ids = List(4) { i ->
            if (i != 0) window.open(REGULAR)
            window.current!!.saved = page("p$i")
            window.selected!!.id
        }
        assertTrue(window.pin(ids[2], true))
        assertTrue(window.pin(ids[2], true))
        window.select(ids[1])
        val expected = listOf("p2", "p0", "p1", "p3")
        window.save()
        val written = disk.writes.last()!!
        assertEquals(1, written.pinnedCount)
        assertEquals(expected, written.tabs.map { it.title })
        val closed = window.removeMany(ids.toSet(), replaceLast = true)
        assertEquals(4, closed.undo!!.size)
        assertEquals(1, window.allTabs().size)
        val spare = window.selected!!.id
        assertTrue(window.reopen(closed.undo.key))
        assertFalse(window.reopen(closed.undo.key))
        assertNull(window.page(spare))
        assertEquals(expected, window.allTabs().map { window.page(it.id)!!.saved!!.title })
        assertEquals("p1", window.current!!.saved!!.title)
        assertEquals(setOf(window.allTabs().first().id), window.pinnedIds)
        assertEquals(1, window.snapshot { it.opened }.values.count { it })
    }

    @Test fun multiCloseSkipsIntermediateRenderersAndRejectsCrossModeOrExpiredIds() {
        window.start {}
        disk.deliver(WindowSession((0..4).map { page("p$it") }, 1))
        assertTrue(window.restoreSession())
        val ids = window.allTabs().map { it.id }
        val removed = window.removeMany(setOf(ids[1], ids[2], ids[3]))
        assertEquals(ids.last(), window.selected!!.id)
        assertEquals(0, window.removeMany(setOf(ids[2], ids.last())).count)
        assertEquals(listOf(ids.first(), ids.last()), window.allTabs().map { it.id })
        window.open(PRIVATE)
        val secret = window.selected!!.id
        assertFalse(window.pin(secret, true))
        assertEquals(0, window.removeMany(setOf(secret, ids.first())).count)
        assertNull(window.removeMany(setOf(secret), replaceLast = true).undo)
        assertTrue(window.reopen(removed.undo!!.key))
        assertEquals("p1", window.current!!.saved!!.title)
        assertEquals((0..4).map { "p$it" }, window.allTabs().map { window.page(it.id)!!.saved!!.title })
    }

    @Test fun delayedUndoAndPurgeNeverAddressTheWrongGroup() {
        window.start {}
        disk.deliver(WindowSession((0..3).map { page("r$it") }, 1, pinnedCount = 1))
        assertTrue(window.restoreSession())
        val ids = window.allTabs().map { it.id }
        assertEquals(setOf(ids[0]), window.pinnedIds)
        val first = window.removeMany(setOf(ids[0])).undo!!
        window.remove(ids[2])
        assertTrue(window.reopen(first.key))
        assertEquals("r0", window.current!!.saved!!.title)
        assertEquals("r2", window.recentlyClosed.single().title)
        val last = window.recentlyClosed.single().key
        window.forgetClosed()
        assertFalse(window.reopen(last))
        assertNull(window.removeMany(setOf(ids[3]), remember = false).undo)
    }

    @Test fun trimPreservesPrivateActiveLinkedAndProtectedPages() {
        window.start {}
        disk.deliver(null)
        val opener = window.current!!.apply { opened = true }
        val child = Page(REGULAR, page("child")).apply { opened = true }
        window.openChild(opener, child, true)
        window.open(PRIVATE)
        val secret = window.current!!.apply { opened = true }
        window.open(REGULAR)
        val playing = window.current!!.apply { opened = true; pinned = true }
        window.open(REGULAR)
        val current = window.current!!.apply { opened = true }
        assertEquals(0, window.trim(0))
        assertTrue(listOf(opener, child, secret, playing, current).all { it.opened })
        playing.pinned = false
        assertEquals(1, window.trim(0))
        assertFalse(playing.opened)
        assertEquals(0, window.trim(0))
    }

    @Test fun foregroundPressureIsIncrementalAndLeavesPinnedRecentAndProtectedTabsLive() {
        window.start {}
        disk.deliver(null)
        val fixed = window.current!!.apply { opened = true }
        assertTrue(window.pin(window.selected!!.id, true))
        val pages = List(12) {
            window.open(REGULAR)
            window.current!!.apply { opened = true }
        }
        pages.first().pinned = true // This page reports that it currently cannot be suspended.
        val before = window.allTabs()
        repeat(5) { attempt ->
            assertTrue(window.releaseOneIdle(6))
            assertEquals(attempt + 1, pages.count { !it.opened })
            assertTrue(pages.first().opened && pages.last().opened && fixed.opened)
        }
        assertFalse(window.releaseOneIdle(6))
        assertEquals(before, window.allTabs())
        assertTrue(pages.takeLast(6).all { it.opened })
        assertEquals(6, window.trim(0)) // the five other idle pages and pinned page
        assertTrue(pages.first().opened && pages.last().opened)
        assertFalse(fixed.opened)
    }

    @Test fun trimUsesSelectionRecencyWithoutChangingTabOrder() {
        window.start {}
        disk.deliver(null)
        val a = window.current!!.apply { opened = true }
        window.open(REGULAR)
        val b = window.current!!.apply { opened = true }
        window.open(REGULAR)
        val c = window.current!!.apply { opened = true }
        val order = window.allTabs()
        window.select(order.first().id)
        assertEquals(1, window.trim(1))
        assertFalse(b.opened)
        assertTrue(a.opened && c.opened)
        assertEquals(order, window.allTabs())
    }
    private fun startWithOffer() {
        window.start {}
        disk.deliver(WindowSession(listOf(page("one"), page("two")), 1))
    }

    private fun restore() {
        startWithOffer()
        assertTrue(window.restoreSession())
    }

    @Test fun historyFilterRemovingLastDocumentWithdrawsTheOffer() {
        startWithOffer()
        window.filterSavedHistory { WindowSession.Tab(EMPTY, "", byteArrayOf()) }
        assertEquals(0, window.restorableTabs)
        assertFalse(window.restoreSession())
        assertNull(disk.writes.single())
        assertEquals(EMPTY, window.current!!.history.position)
    }

    @Test fun historyFilterPreservesRemainingPagesAndSelectsANonEmptyPage() {
        startWithOffer()
        window.filterSavedHistory { if (it.title == "two") WindowSession.Tab(EMPTY, "", byteArrayOf()) else it }
        assertTrue(window.restoreSession())
        assertEquals("one", window.current!!.saved?.title)
        assertEquals(2, window.allTabs().size)
    }

    @Test fun startupOnlyCreatesOneHomeAndExplicitRestoreReplacesItOnce() {
        startWithOffer()
        val initial = window.allTabs().single()
        assertEquals(REGULAR, initial.mode)
        assertEquals(EMPTY, window.current!!.history.position)
        assertNull(window.current!!.saved)
        assertEquals(2, window.restorableTabs)
        window.selectDocument(initial.id)
        window.select(initial.id)
        assertFalse(window.current!!.opened)
        assertTrue(window.restoreSession())
        assertFalse(window.restoreSession())
        assertEquals(listOf("one", "two"), window.snapshot { it.saved?.title }.values.toList())
        assertEquals("two", window.current!!.saved!!.title)
        assertEquals(1, window.snapshot { it.opened }.values.count { it })
    }

    @Test fun emptyCheckpointsAndPrivateBrowsingKeepTheOffer() {
        startWithOffer()
        val initial = window.selected!!.id
        window.current!!.saved = WindowSession.Tab(EMPTY, "", byteArrayOf())
        window.save()
        window.open(PRIVATE)
        assertEquals(0, window.restorableTabs)
        assertFalse(window.restoreSession())
        window.save()
        assertTrue(disk.writes.isEmpty())
        window.select(initial)
        assertTrue(window.restoreSession())
        assertEquals(3, window.allTabs().size)
    }

    @Test fun explicitRestoreRevealsACoveredDocumentButLeavesTheRestSuspended() {
        window.start {}
        disk.deliver(WindowSession(listOf(page("background"),
            WindowSession.Tab(HOME_BEFORE_PAGE, "covered", byteArrayOf(2))), 1))
        assertTrue(window.current!!.history.onHome)
        assertTrue(window.restoreSession())
        assertEquals("covered", window.current!!.saved!!.title)
        assertEquals(PAGE, window.current!!.history.position)
        assertEquals(1, window.snapshot { it.opened }.values.count { it })
        assertTrue(window.back())
        assertTrue(window.forward())
    }

    @Test fun selectionOfEmptyPlaceholderKeepsBlankTabsButResumesVisibleContent() {
        window.start {}
        disk.deliver(WindowSession(listOf(WindowSession.Tab(HOME_AFTER_PAGE, "kept", byteArrayOf(2)),
            WindowSession.Tab(EMPTY, "", byteArrayOf())), 1))
        assertTrue(window.restoreSession())
        assertEquals(2, window.allTabs().size)
        assertEquals("kept", window.current!!.saved!!.title)
        assertTrue(window.current!!.opened)
        window.showHome()
        assertTrue(window.remove(window.selected!!.id))
        assertTrue(window.reopen(window.recentlyClosed.firstOrNull()?.key ?: -1L))
        assertTrue(window.current!!.opened)
        assertFalse(window.current!!.history.onHome)
    }

    @Test fun emptySessionsDoNotOfferRestore() {
        window.start {}
        disk.deliver(WindowSession(listOf(WindowSession.Tab(EMPTY, "", byteArrayOf())), 0))
        assertEquals(0, window.restorableTabs)
        assertFalse(window.restoreSession())
    }

    @Test fun savingFromPrivateRetainsLastRegularSelectionAndSkipsPrivateSnapshot() {
        restore()
        val regular = window.selected!!.id
        window.open(PRIVATE)
        assertFalse(window.selectDocument(regular))
        window.save()
        val saved = disk.writes.single()!!
        assertEquals(listOf("one", "two"), saved.tabs.map { it.title })
        assertEquals(1, saved.selected)
    }

    @Test fun closeBeforeReadDiscardsLateResultWithoutWriting() {
        window.start { fail("closed") }
        window.open(REGULAR)
        assertTrue(window.allTabs().isEmpty())
        window.close()
        disk.deliver(null)
        window.save()
        assertTrue(disk.writes.isEmpty())
    }

    @Test fun unavailableSnapshotsDoNotEraseSessionButExplicitRemovalDoes() {
        restore()
        window.snapshot { it.saved = null }
        window.save()
        assertTrue(disk.writes.isEmpty())
        window.allTabs().forEach { window.remove(it.id) }
        window.save()
        assertNull(disk.writes.single())
    }

    @Test fun droppingUncapturableTabReindexesSelection() {
        restore()
        window.snapshot { if (it.saved?.title == "one") it.saved = null }
        window.save()
        val saved = disk.writes.single()!!
        assertEquals("two", saved.tabs.single().title)
        assertEquals(0, saved.selected)
    }

    @Test fun selectedPageGetsPriorityAtCapacityWithoutReorderingSurvivors() {
        restore()
        repeat(WindowSession.MAX_TABS) {
            window.open(REGULAR)
            window.current!!.saved = page(it.toString())
        }
        window.save()
        val saved = disk.writes.single()!!
        assertEquals(WindowSession.MAX_TABS, saved.tabs.size)
        assertEquals("one", saved.tabs.first().title)
        assertEquals(saved.tabs.lastIndex, saved.selected)
        assertEquals((WindowSession.MAX_TABS - 1).toString(), saved.tabs.last().title)
    }

    @Test fun transientWindowCanStartInPrivateMode() {
        val transient = WindowCoordinator(null, ::Page)
        transient.open(PRIVATE)
        assertEquals(PRIVATE, transient.allTabs().single().mode)
        transient.close()
    }

    @Test fun startupHasNoOldBackOrForwardEntries() {
        startWithOffer()
        assertFalse(window.canBack)
        assertFalse(window.canForward)
        assertFalse(window.back())
        assertFalse(window.forward())
        window.showHome()
        assertEquals(EMPTY, window.current!!.history.position)
        assertEquals(2, window.restorableTabs)
    }

    @Test fun pageBackPrecedesHomeAndForwardRestoresSamePage() {
        restore()
        window.selectDocument(window.selected!!.id)
        val page = window.current!!
        page.canGoBack = true
        assertTrue(window.back())
        assertFalse(page.history.onHome)
        assertTrue(window.back())
        assertTrue(page.history.onHome)
        assertFalse(window.canBack)
        assertTrue(window.canForward)
        assertTrue(window.forward())
        assertFalse(page.history.onHome)
        assertTrue(page.canGoForward)
        assertTrue(window.forward())
        assertFalse(window.canForward)
    }

    @Test fun childBackUncoversThenNavigatesThenReturnsToOpener() {
        restore()
        val opener = window.current!!
        window.selectDocument(window.selected!!.id)
        val child = Page(REGULAR, page("child"))
        child.canGoBack = true
        window.openChild(opener, child, false)
        window.showHome()
        assertTrue(window.back())
        assertTrue(child.canGoBack)
        assertTrue(window.back())
        assertSame(child, window.current)
        assertTrue(window.back())
        assertSame(opener, window.current)
        assertEquals(2, window.allTabs().size)
    }

    @Test fun newRegularSessionReplacesTheOfferWithoutMergingOldTabs() {
        startWithOffer()
        val page = window.current!!
        page.saved = page("new")
        page.history.visit()
        window.save()
        assertEquals("new", disk.writes.single()!!.tabs.single().title)
        assertFalse(window.restoreSession())
        assertTrue(window.back())
        assertEquals(HOME_BEFORE_PAGE, page.history.position)
        assertTrue(window.selectDocument(window.selected!!.id))
        assertEquals(PAGE, page.history.position)
    }

    @Test fun sessionRestoreCanBeDismissedOrDisabledWithoutTouchingOpenTabs() {
        startWithOffer()
        assertEquals(2, window.restorableTabs)
        window.dismissSessionRestore()
        assertEquals(0, window.restorableTabs)
        assertEquals(listOf<WindowSession?>(null), disk.writes)

        val secondDisk = Disk()
        val second = WindowCoordinator(secondDisk, ::Page)
        second.allowSessionRestore(false)
        second.start {}
        secondDisk.deliver(WindowSession(listOf(page("old1"), page("old2")), 0))
        assertEquals(0, second.restorableTabs)
        val active = second.current!!
        active.saved = page("live")
        active.history.visit()
        second.save()
        assertEquals(listOf<WindowSession?>(null, null), secondDisk.writes)
        second.allowSessionRestore(true)
        second.save()
        assertEquals("live", secondDisk.writes.last()!!.tabs.single().title)
    }
}
