package silverpoetry.rainium.design

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

class ReorderSlotsTest {
    @Test fun emptyLastRowSpaceAppendsButOutsideCancels() {
        val ltr = Array(5) { i ->
            val x = i % 4 * 72f
            val y = i / 4 * 80f
            Rect(x, y, x + 72f, y + 72f)
        }
        val rtl = ltr.map { Rect(288f - it.right, it.top, 288f - it.left, it.bottom) }.toTypedArray()
        assertEquals(4, destinationAt(ltr, Offset(254f, 115f), 12f, false))
        assertEquals(4, destinationAt(rtl, Offset(34f, 115f), 12f, false))
        assertEquals(3, destinationAt(ltr, Offset(254f, 57f), 12f, false))
        assertEquals(-1, destinationAt(ltr, Offset(307f, 115f), 12f, false))
        assertEquals(-1, destinationAt(ltr, Offset(200f, 209f), 12f, false))
        assertEquals(-1, destinationAt(ltr, Offset(200f, 110f), 12f, true))
    }

    @Test fun undoPairsEmptyCellsInOrderAndRejectsChangedContent() {
        val prior = listOf("B", null, "C", "A", null)
        assertEquals(listOf(3, 0, 4, 1, 2), permutation(prior, listOf(null, "A", null, "B", "C"))?.toList())
        assertEquals(null, permutation(prior, listOf(null, "A", null, "B", "D")))
        assertEquals(null, permutation(prior, listOf("B")))
    }

    @Test fun previewMatchesInsertionInBothDirectionsIncludingAcrossRows() {
        for (size in 1..36) {
            val indices = (0 until size).toList()
            for (from in indices) for (to in indices) {
                val expected = indices.toMutableList().apply { add(to, removeAt(from)) }
                val actual = MutableList(size) { -1 }
                for (i in indices) actual[slotAfterMove(i, from, to)] = i
                assertEquals("size=$size, from=$from, to=$to", expected, actual)
            }
        }
    }
}
