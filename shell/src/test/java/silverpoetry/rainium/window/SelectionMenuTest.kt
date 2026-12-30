package silverpoetry.rainium.window

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionMenuTest {
    private fun place(top: Int, bottom: Int, height: Int = 800) =
        selectionMenuTop(top, bottom, height, panel = 48, gap = 8, grip = 24)

    @Test fun ordinarySelectionUsesTheSpaceAboveTheText() {
        assertEquals(174, place(230, 257))
    }

    @Test fun firstAndLastLinesLeaveTheGripsClear() {
        assertTrue(place(10, 36) >= 36 + 24 + 8)
        assertTrue(place(771, 799) + 48 <= 771 - 24 - 8)
    }

    @Test fun longSelectionProtectsBothEndpointsEvenAcrossTheFold() {
        assertEquals(376, place(-25, 910))
        val y = place(9, 790)
        assertTrue(y >= 9 + 24 && y + 48 <= 790 - 24)
    }

    @Test fun smallWindowsKeepTheMenuInsideAvailableSpace() {
        assertEquals(0, place(1, 21, height = 28))
        assertTrue(place(34, 57, height = 96) in 0..40)
    }
}
