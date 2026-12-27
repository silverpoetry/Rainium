package silverpoetry.rainium.window

import org.junit.Assert.*
import org.junit.Test

class ScrollPerformanceTest {
    @Test fun excludesUnknownPhasesAndCountsOnlyUiWork() {
        assertEquals(10L, uiWorkNanos(1, 2, 3, 4))
        assertEquals(0L, uiWorkNanos(-1, 2, 3, 4))
        assertEquals(0L, uiWorkNanos(1, -1, 3, 4))
        assertEquals(0L, uiWorkNanos(1, 2, -1, 4))
        assertEquals(0L, uiWorkNanos(1, 2, 3, -1))
    }

    @Test fun reportsOnlyOneValidSamplePerUiCycle() {
        val cycles = ScrollCycles()
        assertFalse(cycles.accept(-1, 8, 4))
        assertFalse(cycles.accept(10, -1, 4))
        assertFalse(cycles.accept(10, 8, 0))
        assertTrue(cycles.accept(10, 8, 4))
        assertFalse(cycles.accept(10, 8, 3))
        assertFalse(cycles.accept(9, 8, 4))
        assertTrue(cycles.accept(12, 16, 20))
        assertTrue(ScrollCycles().accept(10, 8, 4))
    }
}
