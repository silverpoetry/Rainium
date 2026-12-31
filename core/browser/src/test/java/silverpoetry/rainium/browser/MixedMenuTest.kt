package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.BrowserCommand.*
import silverpoetry.rainium.browser.MenuEntry.*

class MixedMenuTest {
    private val first = Addon("a".repeat(32))
    private val second = Addon("b".repeat(32))
    private val toolbar = Toolbar.initial(ToolbarKind.TABLET)

    @Test fun freshActionsJoinTheEditableMenuWithoutOverwritingOptOuts() {
        val ids = linkedSetOf(first.id, second.id)
        fun Toolbar.show() = visibleMenu(false, BrowsingMode.REGULAR, true, true, ids)
        val menu = toolbar.show()
        val at = menu.indexOf(Tool(DESKTOP)) + 1
        assertEquals(listOf(first, second), menu.subList(at, at + 2))
        val moved = listOf(second) + (menu - second - first)
        val changed = toolbar.withDisplayedMenu(menu, moved)
        assertEquals(moved, changed.show())
        assertEquals(setOf(first.id), changed.hiddenMenuExtensions)
        assertEquals(changed, changed.withDefaultActions(ids))
        assertTrue(changed.toggleMenuExtension(first.id).show().contains(first))
        assertTrue(toolbar.visibleMenu(false, BrowsingMode.PRIVATE, true, true, ids).none { it is Addon })
        assertEquals(toolbar, toolbar.withDefaultActions(emptySet()))
        assertEquals(20, toolbar.withDefaultActions((0..19).mapTo(linkedSetOf()) {
            "a".repeat(30) + ('a' + it / 16) + ('a' + it % 16)
        }).menuExtensions.size)
    }

    @Test fun homeOmitsAutomaticAndPinnedActionsButKeepsTheExtensionsTool() {
        val enabled = linkedSetOf(first.id, second.id)
        for (kind in ToolbarKind.entries) {
            val base = Toolbar.initial(kind)
            val bar = base.toggleMenuExtension(first.id)
            fun menu(home: Boolean) = bar.visibleMenu(home, BrowsingMode.REGULAR, true, true, enabled)
            val web = menu(false)
            assertEquals(listOf(first, second), web.filterIsInstance<Addon>())
            assertEquals(base.visibleMenu(true, BrowsingMode.REGULAR, true, true, emptySet()), menu(true))
            assertTrue(Tool(EXTENSIONS) in menu(true))
            assertEquals(web, menu(false))
        }
    }

    @Test fun homeReorderPreservesPageActionPositionsAndOptOuts() {
        val grid = listOf(Tool(BOOKMARKS), first, Tool(REFRESH), Tool(EXTENSIONS))
        val bar = toolbar.withMenu(grid).copy(hiddenMenuExtensions = setOf(second.id))
        val ids = setOf(first.id, second.id)
        val home = bar.visibleMenu(true, BrowsingMode.REGULAR, false, false, ids)
        assertEquals(listOf(Tool(BOOKMARKS), Tool(EXTENSIONS)), home)
        val edited = bar.withDisplayedMenu(home, home.reversed())
        assertEquals(listOf(Tool(EXTENSIONS), first, Tool(REFRESH), Tool(BOOKMARKS)),
            edited.visibleMenu(false, BrowsingMode.REGULAR, false, false, ids))
        assertEquals(bar.hiddenMenuExtensions, edited.hiddenMenuExtensions)
    }

    @Test fun reorderAndRemovalPreserveRelativePositions() {
        val previous = toolbar.copy(menuExtensions = listOf(first.id, second.id))
        assertEquals(listOf(first, second), previous.menu.takeLast(2))
        val grid = listOf(first, Tool(BOOKMARKS), Tool(EXTENSIONS), second, Tool(REFRESH), Tool(SHARE))
        val changed = previous.withMenu(grid)
        assertEquals(grid, changed.menu)
        assertEquals(listOf(0, 3), changed.menuPositions)
        assertEquals(grid - first, changed.toggleMenuExtension(first.id).menu)
        assertEquals(grid - Tool(BOOKMARKS), changed.withMenu(grid - Tool(BOOKMARKS)).menu)
        assertEquals(toolbar.copy(hiddenMenuExtensions = setOf(first.id)),
            toolbar.toggleMenuExtension(first.id).toggleMenuExtension(first.id))
        assertThrows(IllegalArgumentException::class.java) { changed.copy(menuPositions = listOf(1,1)) }
        assertThrows(IllegalArgumentException::class.java) { changed.copy(menuPositions = listOf(0,6)) }
        assertThrows(IllegalArgumentException::class.java) { changed.withMenu(grid + first) }
    }

    @Test fun shareBothZonesWithExtensionsAndSwapWhenTheHeaderIsFull() {
        fun project(bar: Toolbar) = MenuBoard.project(bar, false, BrowsingMode.REGULAR, true, true,
            setOf(first.id), PrivateVisibility())
        val initial = project(toolbar)
        val bar = initial.applyTo(toolbar, initial.move(initial.slots.indexOf(first), 0))
        assertEquals(first, bar.menuHeader.first())
        val full = project(bar)
        val result = full.applyTo(bar, full.move(full.capacity, 0))
        assertEquals(Tool(BOOKMARKS), result.menuHeader.first())
        assertEquals(first, project(result).grid.first())
        assertEquals(bar.menuHeader, MenuShortcut.decode(bar.menuHeader.map(MenuShortcut::key)))
    }

    @Test fun headerPromotesWithoutDuplicatingOrLosingGridPositions() {
        val standard = toolbar.withMenu(listOf(Tool(SITE), Tool(FIND), Tool(SHARE)))
        fun Toolbar.page() = visibleMenu(false, BrowsingMode.REGULAR, true, true, emptySet())
        assertEquals(listOf(Tool(SITE), Tool(SHARE), Tool(MENU_SETTINGS)), standard.menuHeader)
        assertEquals(listOf(Tool(FIND)), standard.page())
        val edited = standard.copy(menuHeader = listOf(Tool(EDIT_MENU), Tool(FIND)))
        assertEquals(listOf(Tool(SITE), Tool(SHARE)), edited.page())
        assertEquals(edited.menuHeader, edited.resetButtons(ToolbarKind.PHONE).menuHeader)
        assertThrows(IllegalArgumentException::class.java) { toolbar.copy(menuHeader = MenuPins.choices.map(::Tool)) }
        assertThrows(IllegalArgumentException::class.java) { toolbar.copy(menuHeader = listOf(Tool(SHARE), Tool(SHARE))) }
    }

    @Test fun visibilityDoesNotMutateTheSavedOrderOrExposeRegularActionsInPrivate() {
        val grid = listOf(first, Tool(REFRESH), second, Tool(BOOKMARKS), Tool(SHARE))
        val bar = toolbar.withMenu(grid).copy(menuHeader = listOf(Tool(MENU_SETTINGS)))
        val both = setOf(first.id, second.id)
        assertEquals(grid, bar.visibleMenu(false, BrowsingMode.REGULAR, true, true, both))
        assertEquals(listOf(Tool(BOOKMARKS)),
            bar.visibleMenu(true, BrowsingMode.REGULAR, false, false, both))
        assertEquals(grid - first, bar.visibleMenu(false, BrowsingMode.REGULAR, true, true, setOf(second.id)))
        assertEquals(listOf(Tool(REFRESH), Tool(SHARE)),
            bar.visibleMenu(false, BrowsingMode.PRIVATE, true, true, both))
        assertEquals(grid, bar.menu)
    }
}
