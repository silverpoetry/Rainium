package silverpoetry.rainium.browser

import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class ExtensionPanelTest {
    private val initial = ExtensionPanel(
        ExtensionShortcut("id", "Action", TabId(), "https://example.test"),
        UUID.randomUUID(), "Action", loading = true,
    )

    @Test fun eitherCallbackOrderPreservesBothAxes() {
        val earlyLoad = initial.copy(loading = false).resized(972, 1296)
        val lateLoad = initial.resized(972, 1296).copy(loading = false)
        assertEquals(earlyLoad, lateLoad)
        assertEquals(972, lateLoad.contentWidth)
        assertEquals(1296, lateLoad.contentHeight)
        assertFalse(lateLoad.loading)
    }

    @Test fun widthChangesCanArriveWithoutAHeightChange() {
        val panel = initial.resized(972, 1296)
        assertSame(panel, panel.resized(0, 666))
        assertSame(panel, panel.resized(972, -1))
        assertSame(panel, panel.resized(972, 1296))
        val next = panel.resized(1040, 1296)
        assertEquals(1040, next.contentWidth)
        assertEquals(panel.instance, next.instance)
    }
}
