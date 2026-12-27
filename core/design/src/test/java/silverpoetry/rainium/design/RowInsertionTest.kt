package silverpoetry.rainium.design

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test

class RowInsertionTest {
    private fun row(rtl: Boolean = false): RowInsertion {
        var edge = 0f
        return RowInsertion(listOf(48f, 160f, 48f, 48f).map { width ->
            val start = edge
            edge += width
            if (rtl) Rect(304f - edge, 0f, 304f - start, 56f) else Rect(start, 0f, edge, 56f)
        }.toTypedArray())
    }

    @Test fun addressPassesEachSmallButtonAtItsOwnMidpoint() {
        for (rtl in listOf(false, true)) {
            val line = row(rtl)
            val direction = if (rtl) -1f else 1f
            assertEquals(1, line.destination(1, direction * 23, 8f))
            assertEquals(2, line.destination(1, direction * 25, 8f))
            assertEquals(3, line.destination(1, direction * 78, 8f))
            assertEquals(0, line.destination(1, direction * -33, 8f))
            assertEquals(-1, line.destination(1, direction * 210, 8f))
            assertEquals(direction * 96, line.move(1, 1, 3).x, .001f)
            assertEquals(direction * -160, line.move(2, 1, 3).x, .001f)
        }
    }

    @Test fun aSmallButtonLeavesAnEqualVacancyWhenCrossingTheAddress() {
        val line = row()
        assertEquals(0, line.destination(0, 79f, 5f))
        assertEquals(1, line.destination(0, 82f, 5f))
        assertEquals(160f, line.move(0, 0, 1).x, .001f)
        assertEquals(-48f, line.move(1, 0, 1).x, .001f)
        assertEquals(-208f, line.move(3, 3, 1).x, .001f)
    }

    @Test fun animatedRestoreAndDragAlwaysAgree() {
        for (rtl in listOf(false, true)) for (from in 0..3) for (to in 0..3) {
            val line = row(rtl)
            val placements = line.rearrange(IntArray(4) { slotAfterMove(it, from, to) })
            for (i in 0..3) assertEquals(line.move(i, from, to).x, placements[i].x, .001f)
        }
    }
}
