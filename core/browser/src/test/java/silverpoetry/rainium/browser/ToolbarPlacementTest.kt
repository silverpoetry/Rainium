package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.BrowserCommand.*
import silverpoetry.rainium.browser.ToolbarKind.*

class ToolbarPlacementTest {
    private val bottom = Toolbar.standard(PHONE)
    private val top = Toolbar.standard(TABLET)

    @Test fun firstRunFollowsTheWindowAndUneditedButtonsSwitchTemplates() {
        assertEquals(PHONE, WindowLayout.resolve(412f, 866f) { false }.kind)
        assertEquals(TABLET, WindowLayout.resolve(980f, 720f) { false }.kind)
        assertEquals(bottom, top.forPlacement(PHONE))
        assertEquals(top, bottom.forPlacement(TABLET))
        assertFalse(FORWARD in bottom.dock.buttons)
        for (width in listOf(360, 390, 432, 640, 960)) {
            val fit = ToolbarFit.measure(top, width, emptyList(), false, true)
            assertTrue(fit.cells.map { it.command }.containsAll(listOf(BACK, FORWARD)))
            if (width <= 432) assertFalse(checkNotNull(fit.tabletBar).newTab)
        }
    }

    @Test fun menuAndScrollPreferencesDoNotFreezeButtons() {
        val edited = bottom.copy(autoHide = false, pins = MenuPins(listOf(PRINT, HISTORY)))
        val projected = edited.afterEdit(bottom, true).forPlacement(TABLET)
        assertEquals(top.copy(autoHide = false, pins = edited.pins), projected)
        assertEquals(edited, projected.forPlacement(PHONE))
    }

    @Test fun editsTravelBothDirectionsAndResetRestoresAutomaticMode() {
        val dock = bottom.dock.copy(slots = bottom.dock.slots + DockSlot(DockZone.TOOLS, DOWNLOADS))
        val first = bottom.copy(dock = dock).afterEdit(bottom, true)
        val second = first.forPlacement(TABLET)
        assertEquals(dock.buttons, second.buttons)
        assertEquals(first, second.forPlacement(PHONE))
        val changed = second.copy(buttons = second.buttons - DOWNLOADS + SHARE).afterEdit(second, false)
        val phone = changed.forPlacement(PHONE)
        assertEquals(changed.buttons, phone.dock.buttons)
        assertEquals(bottom, phone.resetButtons())
        assertEquals(top, phone.resetButtons().forPlacement(TABLET))
        assertEquals(top, changed.resetButtons())
    }

    @Test fun migrationPrefersAnActualEditOverMoreRecentMenuChanges() {
        val existing = top.copy(buttons = top.buttons + HISTORY).fromLegacyLayout()
        val latest = bottom.copy(pins = MenuPins(listOf(PRINT))).fromLegacyLayout()
        val shared = sharedToolbar(listOf(latest, existing))
        assertTrue(HISTORY in shared.forPlacement(PHONE).dock.buttons)
        assertEquals(latest.pins, shared.pins)
        assertFalse(bottom.fromLegacyLayout().customized)
        assertFalse(top.fromLegacyLayout().customized)
    }
}
