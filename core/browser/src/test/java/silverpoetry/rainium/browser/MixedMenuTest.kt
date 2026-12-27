package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.BrowserCommand.*
import silverpoetry.rainium.browser.MenuEntry.*

class MixedMenuTest {
    private val first = Addon("a".repeat(32))
    private val second = Addon("b".repeat(32))
    private val toolbar = Toolbar.initial(ToolbarKind.TABLET)

    @Test fun reorderAndRemovalPreserveRelativePositions() {
        val previous = toolbar.copy(menuExtensions = listOf(first.id, second.id))
        assertEquals(listOf(first, second), previous.menu.takeLast(2))
        val grid = listOf(first, Tool(BOOKMARKS), Tool(EXTENSIONS), second, Tool(REFRESH), Tool(SHARE))
        val changed = previous.withMenu(grid)
        assertEquals(grid, changed.menu)
        assertEquals(listOf(0, 3), changed.menuPositions)
        assertEquals(grid - first, changed.toggleMenuExtension(first.id).menu)
        assertEquals(grid - Tool(BOOKMARKS), changed.withMenu(grid - Tool(BOOKMARKS)).menu)
        assertEquals(toolbar, toolbar.toggleMenuExtension(first.id).toggleMenuExtension(first.id))
        assertThrows(IllegalArgumentException::class.java) { changed.copy(menuPositions = listOf(1,1)) }
        assertThrows(IllegalArgumentException::class.java) { changed.copy(menuPositions = listOf(0,6)) }
        assertThrows(IllegalArgumentException::class.java) { changed.withMenu(grid + first) }
    }

    @Test fun visibilityDoesNotMutateTheSavedOrderOrExposeRegularActionsInPrivate() {
        val grid = listOf(first, Tool(REFRESH), second, Tool(BOOKMARKS), Tool(SHARE))
        val bar = toolbar.withMenu(grid)
        val both = setOf(first.id, second.id)
        assertEquals(grid, bar.visibleMenu(false, BrowsingMode.REGULAR, true, true, both))
        assertEquals(listOf(first, second, Tool(BOOKMARKS)),
            bar.visibleMenu(true, BrowsingMode.REGULAR, false, false, both))
        assertEquals(grid - first, bar.visibleMenu(false, BrowsingMode.REGULAR, true, true, setOf(second.id)))
        assertEquals(listOf(Tool(REFRESH), Tool(SHARE)),
            bar.visibleMenu(false, BrowsingMode.PRIVATE, true, true, both))
        assertEquals(grid, bar.menu)
    }
}
