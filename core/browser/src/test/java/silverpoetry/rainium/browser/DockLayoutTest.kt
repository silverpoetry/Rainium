package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.BrowserCommand.*

class DockLayoutTest {
    private val regular = Toolbar.initial(ToolbarKind.PHONE)
    private val pin = ExtensionShortcut("a".repeat(32), "Test", TabId(), "https://example.org/")
    private fun fit(bar: Toolbar, width: Int = 390) = ToolbarFit.measure(bar, width, listOf(pin), true)
    private fun tool(command: BrowserCommand) = MenuEntry.Tool(command)

    @Test fun rolesAreOnlyDefaultsAndAnyActionCanBeAddedOrRemoved() {
        val custom = regular.withSlots(listOf(MENU, TABS, null, ADDRESS, HOME))
        assertEquals(listOf(BACK, ADDRESS, REFRESH, TABS, MENU), custom.dock.buttons)
        assertEquals(listOf(1, 2, 2), DockZone.entries.map { z -> custom.dock.slots.count { it.zone == z } })
        for (command in DockLayout.choices - custom.dock.buttons.toSet()) {
            val next = requireNotNull(fit(custom).addToDock(custom, tool(command)))
            assertEquals(6, fit(next).cells.size)
            assertEquals(custom.slots, next.slots)
            assertEquals(custom.holds, next.holds)
            val bound = next.copy(dock = next.dock.bind(command, if (command == NEW_PRIVATE) REFRESH else NEW_PRIVATE))
            val pos = bound.dock.slots.indexOfFirst { it.command == command }
            val removed = fit(bound).place(bound, pos, null)
            assertNull(removed.dock.holds[command])
            assertNull(fit(removed).cells[pos].entry)
            assertEquals(next, fit(removed).addToDock(removed, tool(command)))
            assertEquals(custom, fit(removed).dockEdit(removed, null, pos, DockDrop.CLOSE_GAP))
        }
    }

    @Test fun everyVisibleItemCanCrossEachCapsuleWithoutLosingAnExtensionOrBinding() {
        val bar = regular.toggleExtension(pin.id)
        val before = fit(bar)
        assertEquals(listOf(tool(BACK), MenuEntry.Addon(pin.id), tool(ADDRESS), tool(REFRESH), tool(TABS), tool(MENU)), before.order)
        for (i in before.cells.indices) for (j in before.cells.indices) {
            val moved = before.move(bar, i, j)
            assertEquals(before.order.toMutableList().apply { add(j, removeAt(i)) }, fit(moved).order)
            assertEquals(bar.dock.holds, moved.dock.holds)
            assertEquals(bar.slots, moved.slots)
            assertEquals(listOf(pin.id), moved.extensions)
            assertEquals(DockZone.PAGE, fit(moved).cells.single { it.command == ADDRESS }.zone)
        }
        assertEquals(before.order, fit(requireNotNull(fit(regular).addToDock(regular, MenuEntry.Addon(pin.id)))).order)
        val right = before.move(bar, 1, 2)
        assertEquals(2, fit(right).cells.indexOfFirst { it.extension == pin })
        val left = before.move(bar, 1, 0)
        assertEquals(pin, fit(left).cells.first().extension)
        assertEquals(listOf(pin), fit(left).pinned)
        val privateFit = ToolbarFit.measure(left,390,emptyList(),true)
        assertTrue(privateFit.pinned.isEmpty())
        assertFalse(MenuEntry.Addon(pin.id) in privateFit.order)
        assertEquals(before.order - MenuEntry.Addon(pin.id),privateFit.order)
        val removed = fit(left).place(left,0,null)
        assertTrue(removed.extensions.isEmpty())
        assertNull(fit(removed).order.first())
        assertEquals(left,fit(removed).addToDock(removed, MenuEntry.Addon(pin.id)))
    }

    @Test fun widthChangesKeepTheStoredOrderAndSwapsNeverDeleteHiddenControls() {
        var large = regular.toggleExtension(pin.id)
        for (command in listOf(FORWARD, NEW_TAB, SITE)) {
            large = requireNotNull(fit(large,600).addToDock(large,tool(command)))
        }
        for (width in 240..730) {
            val layout = fit(large,width)
            val all = (layout.cells + layout.hidden).sortedBy { it.position }
            assertEquals(fit(large,600).order, all.map { it.entry })
            assertTrue(layout.cells.map { it.command }.containsAll(Toolbar.anchors))
            val room = minOf(width, ToolbarFit.MAX_FLOATING_DP) - 2 * (layout.outerDp + layout.gapDp)
            assertTrue(room - 48 * (layout.cells.size - 1) >= 88)
            assertTrue(layout.cells.take(layout.navigationCount).all { it.zone == DockZone.NAVIGATION })
            assertTrue(layout.cells.takeLast(layout.toolCount).all { it.zone == DockZone.TOOLS })
            if (layout.hidden.isNotEmpty()) assertNull(layout.addToDock(large,tool(SHARE)))
            if (width % 7 != 0) continue
            for (extra in layout.hidden) for (cell in layout.cells) {
                if (cell.command in Toolbar.anchors) continue
                val swapped = requireNotNull(layout.dockEdit(large, extra.entry, cell.position, DockDrop.REPLACE))
                assertEquals(extra.entry, fit(swapped,width).cells.single { it.position == cell.position }.entry)
                assertEquals(cell.entry, fit(swapped,width).hidden.single { it.position == extra.position }.entry)
            }
        }
    }

    @Test fun positionsAndCommandsAreValidated() {
        val layout = regular.dock
        val before = fit(regular)
        for (i in Toolbar.anchors) {
            val position = layout.buttons.indexOf(i)
            assertThrows(IllegalArgumentException::class.java) { before.place(regular,position,null) }
            assertNull(before.dockEdit(regular,tool(HOME),position,DockDrop.REPLACE))
        }
        assertThrows(IllegalArgumentException::class.java) { layout.copy(slots = layout.slots + layout.slots.last()) }
        assertThrows(IllegalArgumentException::class.java) { layout.copy(slots = layout.slots.reversed()) }
        assertThrows(IllegalArgumentException::class.java) { layout.bind(HOME,REFRESH) }
        assertNull(before.dockEdit(regular,MenuEntry.Addon("bad"),0,DockDrop.REPLACE))
        assertNull(before.dockEdit(regular,tool(HOME),0,DockDrop.BEFORE,source=2))
        assertEquals(listOf(REFRESH, ADDRESS, BACK, TABS, MENU),
            fit(regular).place(regular,0,REFRESH).dock.buttons)
    }
}
