package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.BrowserCommand.*
import silverpoetry.rainium.browser.BrowsingMode.*

class MenuScopeTest {
    @Test fun noPageOnlyCommandsOnHome() {
        val pins = MenuPins()
        assertEquals(listOf(BOOKMARKS,HISTORY,DOWNLOADS,EXTENSIONS,NEW_TAB,NEW_PRIVATE,CLOSE_TAB,OPEN_FILE),
            pins.visible(true, REGULAR, false, false))
        assertTrue(FORWARD in pins.visible(true, REGULAR, false, true))
        assertEquals(pins.items, pins.visible(false, REGULAR, false, false))
        assertEquals(pins.items, pins.visible(false, REGULAR, true, true))
    }

    @Test fun preserveCustomOrderAndHideRegularRecordsInPrivateMode() {
        val pins = MenuPins(listOf(NEW_PRIVATE, BOOKMARKS, OPEN_FILE, PIN_HOME, HISTORY, VIDEOS, DOWNLOADS))
        assertEquals(listOf(NEW_PRIVATE, OPEN_FILE, DOWNLOADS), pins.visible(true, PRIVATE, false, false))
        assertEquals(listOf(NEW_PRIVATE, OPEN_FILE, VIDEOS, DOWNLOADS), pins.visible(false, PRIVATE, false, false))
        assertEquals(7, pins.items.size)
    }
}
