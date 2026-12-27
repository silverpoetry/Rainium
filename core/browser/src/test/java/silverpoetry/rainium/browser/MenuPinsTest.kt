package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.BrowserCommand.*

class MenuPinsTest {
    @Test fun invalidLayoutsFailBeforeWriting() {
        for (invalid in listOf(listOf(MENU), listOf(STOP), listOf(HOME, HOME), listOf(DIAGNOSTICS))) {
            assertThrows(IllegalArgumentException::class.java) { MenuPins(invalid) }
        }
        assertThrows(IllegalArgumentException::class.java) { MenuPins().move(BOOKMARKS, -1) }
    }

    @Test fun allRowsShareTheSameOrder() {
        val ordered = MenuPins()
        assertEquals(listOf(BOOKMARKS, HISTORY, DOWNLOADS, EXTENSIONS), ordered.items.take(4))
        assertEquals(ordered.items, ordered.items.distinct())
        val moved = ordered.move(BOOKMARKS, 5)
        assertEquals(BOOKMARKS, moved.items[5])
        assertFalse(BOOKMARKS in moved.toggle(BOOKMARKS).items)
        assertTrue(MenuPins.choices.containsAll(ordered.items))
    }

    @Test fun gapsPreservePositionsAndForgetRemovedHolds() {
        val bar = Toolbar.initial(ToolbarKind.PHONE).bind(HOME, NEW_TAB)
        val gap = bar.withSlots(bar.slots.dropLast(1) + null)
        assertNull(gap.slots.last())
        assertFalse(HOME in gap.holds)
        assertEquals(bar.slots.take(4), gap.slots.take(4))
        val filled = gap.withSlots(gap.slots.dropLast(1) + REFRESH)
        assertTrue(filled.gaps.isEmpty())
        assertEquals(REFRESH, filled.buttons.last())
        assertThrows(IllegalArgumentException::class.java) { bar.copy(gaps = setOf(-1)) }
    }

    @Test fun privateHistoryCannotBeInvokedFromPins() {
        val tab = TabInfo(TabId(), BrowsingMode.PRIVATE)
        val ctx = CommandContext(WindowState(tabs = listOf(tab), selected = tab), NavigationPolicy.HTTPS, true)
        assertTrue(HISTORY in MenuPins().items)
        assertFalse(ctx.enabled(HISTORY))
    }
}
