package silverpoetry.rainium.design

import org.junit.Assert.*
import org.junit.Test

class CommandPopupTest {
    @Test fun backClosesOnlyTheTopLayerAndWaitsForItsExit() {
        var choices: Boolean? = true
        var visible = true
        var dismissals = 0
        fun back() = dismissCommandLayer(visible, choices, { choices = false }) {
            visible = false
            dismissals++
        }

        back()
        assertEquals(false, choices)
        assertTrue(visible)
        back()
        assertEquals(0, dismissals)

        choices = null // onDismissFinished
        back()
        assertFalse(visible)
        back()
        assertEquals(1, dismissals)
    }

    @Test fun closingParentIgnoresBackEvenWithAnAttachedChild() {
        dismissCommandLayer(false, true, { fail("child was closing") }, { fail("duplicate dismiss") })
    }
}
