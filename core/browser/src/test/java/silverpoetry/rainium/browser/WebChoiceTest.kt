package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class WebChoiceTest {
    private val rows = listOf(
        WebChoice.Row("Group", true, false, false),
        WebChoice.Row("A", false, true, true),
        WebChoice.Row("B", false, false, true),
        WebChoice.Row("C", false, true, false)
    )

    @Test fun groupedSingleChoiceKeepsDocumentIndex() {
        val replies = mutableListOf<IntArray?>()
        val request = WebChoice(rows, false) { replies.add(it) }
        for (invalid in listOf(emptySet(), setOf(-1), setOf(0), setOf(2), setOf(4), setOf(1, 3))) {
            assertFalse(request.confirm(invalid))
        }
        assertTrue(replies.isEmpty())
        assertTrue(request.confirm(setOf(3)))
        assertFalse(request.confirm(setOf(1)))
        request.cancel()
        assertArrayEquals(intArrayOf(3), replies.single())
    }

    @Test fun preserveDisabledSelectionAndSortByDocumentOrder() {
        var result: IntArray? = null
        val request = WebChoice(rows, true) { result = it }
        assertEquals(setOf(1, 2), request.initial)
        assertFalse(request.confirm(setOf(3)))
        assertTrue(request.confirm(setOf(3, 2)))
        assertArrayEquals(intArrayOf(2, 3), result)
    }

    @Test fun emptySelectionIsDifferentFromCancelOrInvalidation() {
        val replies = mutableListOf<IntArray?>()
        fun request() = WebChoice(rows.take(2), true) { replies.add(it) }
        assertTrue(request().confirm(emptySet()))
        request().apply { cancel(); cancel() }
        request().apply { invalidate(); cancel(); assertFalse(confirm(setOf(1))) }
        assertEquals(2, replies.size)
        assertArrayEquals(intArrayOf(), replies[0])
        assertNull(replies[1])
    }
}
