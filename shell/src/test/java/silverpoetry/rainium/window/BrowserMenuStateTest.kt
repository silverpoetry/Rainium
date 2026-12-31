package silverpoetry.rainium.window

import org.junit.Assert.*
import org.junit.Test

class BrowserMenuStateTest {
    @Test fun sharePreviewUsesOnlyTheOfferedAddressAndTitle() {
        val link = "https://example.test/a?x=3"
        assertEquals("我的网页 标题", shareTitle(" 我的网页\n标题 ", link, "example.test"))
        assertEquals("example.test", shareTitle(link, link, "example.test"))
        assertEquals("example.test", shareTitle("", link, "example.test"))
        assertEquals("example.test", shareTitle("\u202E", link, "example.test"))
    }
    @Test fun directShortcutIsTheRootThroughExit() {
        val menu = BrowserMenuState()
        menu.open("paper")
        assertTrue(menu.visible)
        assertTrue(menu.entry.extensions)
        assertFalse(menu.popExtensions())
        menu.dismiss()
        assertFalse(menu.visible)
        assertTrue(menu.entry.extensions)
        assertEquals("paper", menu.entry.shortcutId)
    }

    @Test fun onlyNestedExtensionsPopToGrid() {
        val menu = BrowserMenuState()
        menu.open()
        assertFalse(menu.entry.extensions)
        menu.showExtensions()
        assertTrue(menu.entry.nested)
        assertTrue(menu.popExtensions())
        assertFalse(menu.entry.extensions)
        assertFalse(menu.popExtensions())
    }

    @Test fun interruptedExitDoesNotAnimateFromThePreviousPage() {
        val menu = BrowserMenuState()
        menu.open()
        menu.showExtensions()
        val previous = menu.entry
        menu.dismiss()
        menu.open()
        assertNotSame(previous, menu.entry)
        assertFalse(menu.entry.extensions)
        assertTrue(previous.extensions)
        menu.dismiss()
        menu.open("one")
        val direct = menu.entry
        menu.dismiss()
        menu.open("two")
        assertNotSame(direct, menu.entry)
        menu.dismiss()
        menu.open()
        assertNull(menu.entry.shortcutId)
        assertFalse(menu.entry.extensions)
    }
}
