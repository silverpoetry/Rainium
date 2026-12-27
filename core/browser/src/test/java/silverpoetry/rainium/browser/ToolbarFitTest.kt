package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.BrowserCommand.*

class ToolbarFitTest {
    @Test fun liveHistoryKeepsSavedPositionsAndReservesSpaceForTheHost() {
        val saved = Toolbar.initial(ToolbarKind.PHONE)
        for (dp in listOf(320, 360, 390, 430, 600)) {
            val fit = ToolbarFit.measure(saved, dp, emptyList(), floating = true)
            val pair = checkNotNull(HistoryPair.forBar(fit))
            assertEquals(listOf(BACK, FORWARD), pair.cells.take(2).map { it.command })
            assertEquals(fit.cells, pair.cells.filter { it.position >= 0 })
            assertTrue(fit.addressDp - HistoryPair.BUTTON >= 48)
            assertFalse(FORWARD in saved.dock.buttons)
        }
        val tablet = Toolbar.initial(ToolbarKind.TABLET)
        assertFalse(checkNotNull(HistoryPair.forBar(top(tablet))).inserted)
        assertNull(HistoryPair.forBar(top(tablet.move(BACK, 1))))
        assertNull(HistoryPair.forBar(top(tablet.toggle(BACK))))
        assertNull(HistoryPair.forBar(top(tablet.move(FORWARD, 4))))
        assertTrue(checkNotNull(HistoryPair.forBar(top(tablet.toggle(FORWARD)))).inserted)
    }

    @Test fun forwardNeverEvictsHomeRefreshOrAPinnedExtension() {
        val pin = ExtensionShortcut("a".repeat(32), "Test", TabId(), "https://example.org/")
        for (pageAction in listOf(HOME, REFRESH)) {
            val dock = DockLayout()
            val saved = Toolbar.initial(ToolbarKind.PHONE).copy(
                extensions = listOf(pin.id),
                dock = dock.copy(slots = dock.slots.map { if (it.command == REFRESH) it.copy(command = pageAction) else it }),
            )
            for (dp in 280..600) for (choices in listOf(emptyList(), listOf(pin))) {
                val fit = ToolbarFit.measure(saved, dp, choices, floating = true)
                val pair = HistoryPair.forBar(fit)
                if (fit.addressDp < 96 || fit.cells.none { it.command == BACK }) {
                    assertNull(pair)
                    continue
                }
                checkNotNull(pair)
                assertEquals(fit.cells, pair.cells.filterNot { it.command == FORWARD })
                assertEquals(1, pair.cells.count { it.command == FORWARD })
                if (dp == 390) {
                    assertTrue(pair.cells.any { it.command == pageAction })
                    assertEquals(choices, pair.cells.mapNotNull { it.extension })
                }
            }
        }
    }

    private fun top(bar: Toolbar, width: Int = 960) =
        ToolbarFit.measure(bar, width, emptyList(), floating = false, floatingTop = true)

    @Test fun removingTabletToolReclaimsItsWidthAndCapacity() {
        val original = Toolbar.initial(ToolbarKind.TABLET)
        val added = original.toggle(SHARE)
        val after = top(added).place(added, added.buttons.indexOf(SHARE), null)
        assertTrue("removed tablet button left a saved gap", after.gaps.isEmpty())
        assertEquals(original, after)
    }

    @Test fun tabletAcceptsToolsOnEitherSideOfTheHost() {
        val original = Toolbar.initial(ToolbarKind.TABLET)
        val rail = top(original)
        for (drop in listOf(DockDrop.BEFORE, DockDrop.AFTER)) {
            val changed = checkNotNull(rail.dockEdit(original, MenuEntry.Tool(SHARE),
                rail.cells[rail.addressIndex].position, drop)) { "no drop target in address group" }
            val result = top(changed)
            val index = result.addressIndex + if (drop == DockDrop.BEFORE) -1 else 1
            assertEquals(SHARE, result.cells[index].command)
            assertEquals(DockZone.PAGE, result.cells[index].zone)
            assertEquals(rail.tabletBar?.leading, result.tabletBar?.leading)
            assertEquals(rail.tabletBar?.trailing, result.tabletBar?.trailing)
            assertEquals(original, result.place(changed, result.cells[index].position, null))
        }
    }

    @Test fun tabletCanMoveExistingControlIntoAndOutOfAddressWithoutLosingItsBinding() {
        val original = Toolbar.initial(ToolbarKind.TABLET).bind(HOME, BOOKMARKS)
        val index = original.buttons.indexOf(HOME)
        val host = original.buttons.indexOf(ADDRESS)
        val inside = checkNotNull(top(original).dockEdit(original, MenuEntry.Tool(HOME), host, DockDrop.AFTER, index))
        assertEquals(original.buttons, inside.buttons)
        assertEquals(setOf(HOME), inside.pageButtons)
        assertEquals(original.holds, inside.holds)
        val replaced = top(inside).place(inside, index, SHARE)
        assertEquals(setOf(SHARE), replaced.pageButtons)
        assertFalse(HOME in replaced.holds)
        val restored = top(inside).dockEdit(inside, MenuEntry.Tool(HOME), index + 1, DockDrop.BEFORE, index)
        assertEquals(original, restored)
    }

    @Test fun crowdedCapsuleLeavesATappableHostWhenPinsOrButtonsCollapse() {
        val pins = List(3) { ExtensionShortcut(('a' + it).toString().repeat(32), "Test", TabId(), "") }
        val stock = Toolbar.defaults(ToolbarKind.TABLET).toggle(BOOKMARKS).toggle(SHARE)
        val full = stock.copy(extensions = pins.map { it.id }, pageButtons = stock.buttons.toSet() - ADDRESS)
        for (width in 240..1450 step 5) {
            val fit = ToolbarFit.measure(full, width, pins, false, floatingTop = true)
            val group = checkNotNull(fit.tabletBar)
            assertTrue(group.hostWidth >= 88)
            assertEquals(group.hostWidth + 48 * (fit.cells.size - 1 + fit.pinned.size), group.addressWidth)
            assertEquals(width, group.leading + group.beforeAddress + group.addressWidth +
                group.afterAddress + group.trailing + 2 * fit.outerDp)
            assertTrue(fit.cells.map { it.command }.containsAll(Toolbar.anchors))
            assertNull(fit.addToDock(full, MenuEntry.Tool(SITE)))
            assertEquals(full.buttons, (fit.cells + fit.hidden).sortedBy { it.position }.map { it.command })
        }
        val narrow = top(full, 350)
        val hidden = narrow.hidden.first()
        val after = narrow.place(full, hidden.position, null)
        assertEquals(full.buttons - hidden.command, after.buttons)
        assertEquals(full.extensions, after.extensions)
        assertTrue(after.gaps.isEmpty())
        assertTrue(after.overflow.none { after.buttons[it] in Toolbar.anchors })
    }

    @Test fun onlyTabletGapsCollapseAndOverflowKeepsItsCommand() {
        val tablet = Toolbar.initial(ToolbarKind.TABLET)
        val old = tablet.copy(gaps = setOf(0, 3, 8), overflow = setOf(1, 3, 5))
        assertEquals(tablet.copy(overflow = setOf(0, 3)), old.compactTablet())
        val phone = Toolbar.initial(ToolbarKind.PHONE).copy(gaps = setOf(2))
        assertSame(phone, phone.compactTablet())
    }

    @Test fun groupedTabletPreservesTargetsAndCentersFieldWhereSpaceAllows() {
        val stock = Toolbar.defaults(ToolbarKind.TABLET)
        val pins = List(3) { ExtensionShortcut(('a' + it).toString().repeat(32), "Test", TabId(), "") }
        for (width in 240..1450 step 5) for (index in stock.buttons.indices) for (count in 0..3) {
            val bar = stock.move(ADDRESS, index - stock.buttons.indexOf(ADDRESS)).copy(extensions = pins.take(count).map { it.id })
            val fit = ToolbarFit.measure(bar, width, pins, false, floatingTop = true)
            val group = checkNotNull(fit.tabletBar)
            assertFalse(fit.floating)
            assertTrue(fit.cells.map { it.command }.containsAll(Toolbar.anchors))
            assertEquals(bar.slots, (fit.cells + fit.hidden).sortedBy { it.position }.map { it.command })
            assertEquals(width, group.leading + group.beforeAddress + group.addressWidth +
                group.afterAddress + group.trailing + 2 * fit.outerDp)
            assertTrue(group.addressWidth >= 88 + fit.pinned.size * 48)
            assertTrue(group.editingWidth >= group.addressWidth)
            val left = group.leading + group.beforeAddress
            val right = group.trailing + group.afterAddress
            val grows = group.editingWidth - group.addressWidth
            assertTrue(group.beforeAddress >= grows / 2 && group.afterAddress >= grows / 2)
            if (width >= 1024) assertTrue(kotlin.math.abs(left - right) <= 1)
        }
        val added = stock.toggle(NEW_TAB)
        val fit = ToolbarFit.measure(added, 980, emptyList(), false, floatingTop = true)
        assertFalse(checkNotNull(fit.tabletBar).newTab)
        assertNull(ToolbarFit.measure(stock, 980, emptyList(), false).tabletBar)
    }

    @Test fun noLostAnchorsAtAnyWidth() {
        for (kind in ToolbarKind.entries) for (width in 240..960 step 8) for (floating in listOf(false, true)) {
            val bar = Toolbar.defaults(kind)
            val fit = ToolbarFit.measure(bar, width, emptyList(), floating)
            assertTrue(fit.cells.map { it.command }.containsAll(Toolbar.anchors))
            val room = (if (fit.floating) minOf(width, ToolbarFit.MAX_FLOATING_DP) else width) -
                2 * fit.outerDp - 48 * (fit.cells.size - 1) - 2 * fit.gapDp
            assertTrue(room >= 88)
            val saved = if (fit.floating) bar.dock.buttons else bar.slots
            assertEquals(saved, (fit.cells + fit.hidden).sortedBy { it.position }.map { it.command })
            assertEquals(kind == ToolbarKind.PHONE && floating, fit.floating)
        }
    }

    @Test fun hiddenCommandsKeepTheirSavedPositionsAcrossMoves() {
        val original = Toolbar.defaults(ToolbarKind.TABLET)
        val fit = ToolbarFit.measure(original, 276, emptyList(), false)
        val moved = fit.move(original, fit.addressIndex, 0)
        assertFalse(fit.hidden.isEmpty())
        assertEquals(ADDRESS, moved.buttons.first())
        for (cell in fit.hidden) assertEquals(cell.command, moved.slots[cell.position])
        assertEquals(NEW_TAB, moved.holds[TABS])
        assertEquals(original, ToolbarFit.measure(moved, 276, emptyList(), false).move(moved, 0, fit.addressIndex))
    }

    @Test fun changingButtonsDoesNotReplaceTheVisibleRow() {
        val pin = ExtensionShortcut("a".repeat(32), "Test", TabId(), "https://example.org/")
        for (kind in ToolbarKind.entries) for (width in 240..636 step 12) {
            for (pinned in listOf(true, false)) {
                val before = Toolbar.defaults(kind).bind(FORWARD, NEXT_TAB).let { if (pinned) it.toggleExtension(pin.id) else it }
                fun fit(t: Toolbar) = ToolbarFit.measure(t, width, listOf(pin), false)
                val rail = fit(before)
                fun verify(next: Toolbar) {
                    val result = fit(next)
                    assertEquals(rail.cells.map { it.position }, result.cells.map { it.position })
                    assertEquals(rail.hidden.map { it.position }, result.hidden.map { it.position })
                    assertEquals(rail.pinned, result.pinned)
                    assertTrue(result.cells.map { it.command }.containsAll(Toolbar.anchors))
                }
                for ((i, cell) in rail.cells.withIndex()) {
                    verify(rail.move(before, i, rail.cells.lastIndex))
                    if (cell.command in Toolbar.anchors) continue
                    val removed = rail.place(before, cell.position, null)
                    val added = if (kind == ToolbarKind.TABLET) {
                        assertTrue(removed.gaps.isEmpty())
                        assertEquals(before.buttons - cell.command, removed.buttons)
                        assertTrue(fit(removed).cells.map { it.command }.containsAll(Toolbar.anchors))
                        rail.place(before, cell.position, SEARCH_SETTINGS)
                    } else {
                        verify(removed)
                        fit(removed).place(removed, cell.position, SEARCH_SETTINGS)
                    }
                    verify(added)
                    assertEquals(SEARCH_SETTINGS, fit(added).cells[i].command)
                    for (other in rail.hidden) {
                        val swapped = rail.place(before, cell.position, other.command)
                        verify(swapped)
                        assertEquals(before.holds, swapped.holds)
                        assertEquals(other.command, fit(swapped).cells[i].command)
                        assertEquals(cell.command, swapped.slots[other.position])
                    }
                }
            }
        }
    }

    @Test fun coreControlsNeverBecomeReplacementTargets() {
        val bar = Toolbar.defaults(ToolbarKind.PHONE)
        val fit = ToolbarFit.measure(bar, 390, emptyList(), false)
        for (anchor in Toolbar.anchors) {
            assertThrows(IllegalArgumentException::class.java) { fit.place(bar, bar.slots.indexOf(anchor), null) }
            assertThrows(IllegalArgumentException::class.java) { fit.place(bar, 0, anchor) }
        }
        assertThrows(IllegalArgumentException::class.java) { bar.copy(overflow = setOf(bar.slots.size)) }
    }

    @Test fun filteringNeverDropsHiddenMenuEntriesOrPrivatePins() {
        val original = Toolbar.initial(ToolbarKind.PHONE).toggleMenuExtension("a".repeat(32))
        val home = original.visibleMenu(true, BrowsingMode.REGULAR, false, false, emptySet())
        val reordered = home.reversed()
        val changed = original.withDisplayedMenu(home, reordered)
        assertEquals(reordered, changed.visibleMenu(true, BrowsingMode.REGULAR, false, false, emptySet()))
        original.menu.forEachIndexed { i, item -> if (item !in home) assertEquals(item, changed.menu[i]) }
        val removed = changed.withDisplayedMenu(reordered, reordered.drop(1))
        assertEquals(changed.menu - reordered.first(), removed.menu)
        assertEquals(original.menuExtensions, removed.menuExtensions)
        assertTrue(removed.visibleMenu(false, BrowsingMode.PRIVATE, true, true, setOf("a".repeat(32)))
            .none { it is MenuEntry.Addon })
    }
}
