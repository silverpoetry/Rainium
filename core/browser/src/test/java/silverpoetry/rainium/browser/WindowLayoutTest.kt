package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.BrowserOption.*

class WindowLayoutTest {
    private val flags = mutableMapOf<BrowserOption, Boolean>()
    private fun layout(w: Int, h: Int) = WindowLayout.resolve(w.toFloat(), h.toFloat()) { flags[it] ?: it.initial }

    @Test fun floatingDefaultsAndSplitWindows() {
        assertFalse(layout(390, 844).tablet)
        assertFalse(layout(844, 390).tablet)
        assertFalse(layout(639, 600).tablet)
        assertFalse(layout(640, 479).tablet)
        assertTrue(layout(640, 480).tablet)
        assertTrue(layout(1024, 701).tablet)
        assertTrue(layout(390, 844).floating)
        assertTrue(layout(1024, 701).floatingTop)
        assertTrue(DOCK_BLUR.initial)
        for (kind in ToolbarKind.entries) {
            assertTrue(Toolbar.defaults(kind).autoHide)
            assertTrue(Toolbar.initial(kind).autoHide)
            assertFalse(Toolbar.initial(kind).copy(autoHide = false).compactTablet().autoHide)
        }
    }

    @Test fun overridesStayWithinTheRelevantWindowAndRestoreTheDock() {
        flags[MIUIX] = true
        val phone = layout(382, 700)
        assertTrue(phone.floating)
        val tablet = layout(1024, 701)
        assertFalse(tablet.floating)
        flags[tablet.switch] = tablet.overrideForTablet(false)
        assertTrue(layout(1024, 701).floating)
        flags[phone.switch] = phone.overrideForTablet(true)
        assertTrue(layout(382, 700).tablet)
        assertFalse(layout(382, 700).floating)
        assertTrue(layout(1024, 701).floating)
        flags[phone.switch] = phone.overrideForTablet(false)
        assertTrue(layout(382, 700).floating)
        flags[DOCK_BLUR] = false
        assertTrue(layout(382, 700).floating)
        flags[MIUIX] = false
        flags[DOCK_BLUR] = true
        assertFalse(layout(382, 700).floating)
        assertFalse(layout(1024, 701).floating)
    }
}
