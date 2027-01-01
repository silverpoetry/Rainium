package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.BrowserCommand.*

class NavigationPreferencesTest {
    private val settings = MenuEntry.Tool(MENU_SETTINGS)

    @Test fun oldAndEditedMenusAlwaysExposeSettingsExactlyOnce() {
        for (kind in ToolbarKind.entries) for (mode in BrowsingMode.entries) for (home in listOf(false, true)) {
            val standard = Toolbar.defaults(kind)
            val full = listOf(SITE, SHARE, HISTORY, DOWNLOADS).map { MenuEntry.Tool(it) }
            for (row in listOf(emptyList(), full, MenuShortcut.defaults)) {
                val bar = standard.copy(menuHeader = row)
                val board = MenuBoard.project(bar, home, mode, true, true, emptySet(), PrivateVisibility())
                fun checkMenu(layout: MenuBoard) {
                    assertEquals(1, (layout.top + layout.grid).count { it == settings })
                    assertFalse(settings in layout.available)
                    assertFalse(layout.removable(settings))
                }
                checkMenu(board)
                for (from in board.slots.indices) for (to in board.slots.indices) {
                    val moved = board.move(from, to)
                    checkMenu(moved)
                    if (moved != board && (board.slots[from] == settings || board.slots[to] == settings)) {
                        val saved = board.applyTo(bar, moved)
                        checkMenu(MenuBoard.project(saved, home, mode, true, true, emptySet(), PrivateVisibility()))
                    }
                }
            }
        }
    }

    @Test fun explicitStartPagesAreWebOnlyOrBlank() {
        assertEquals("about:blank", StartPage.read(StartPage.BLANK))
        assertTrue(StartPage.address("example.org/path")!!.startsWith("https://example.org/path"))
        for (bad in listOf("", "//foo.example", "file:///tmp/x", "https://a:b@example.org", "not a url")) {
            assertNull(bad, StartPage.address(bad))
            assertEquals("", StartPage.read(bad))
        }
        assertEquals("", StartPage.read(true))
        assertEquals("", StartPage.read("javascript:alert(1)"))
    }
}
