package silverpoetry.rainium.browser

import java.time.LocalDateTime
import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.PageField.Calendar
import silverpoetry.rainium.browser.PageField.Kind.*

class PageFieldTest {
    private fun field(kind: PageField.Kind, min: Double = Double.NaN, max: Double = Double.NaN,
                      step: Double = 1.0, complete: (Double?) -> Unit = {}) =
        Calendar(kind, Double.NaN, min, max, step, emptyList(), complete)

    @Test fun weeksUseIsoYearAndMonday() {
        val week = field(WEEK)
        val day = LocalDateTime.parse("2021-01-03T23:59")
        assertEquals("2020 年 第 53 周", week.weekDescription(day))
        assertEquals(LocalDateTime.parse("2020-12-28T00:00"), week.decode(week.encode(day)))
        assertFalse(week.permits(0.0))
        assertTrue(week.permits(-3 * Calendar.DAY))
    }

    @Test fun localValuesNeverApplyAZoneOffset() {
        val local = LocalDateTime.parse("2024-02-29T13:14:15.876")
        val picker = field(DATE_TIME)
        assertEquals(local, picker.decode(picker.encode(local)))
        assertEquals(0.0, field(MONTH).encode(LocalDateTime.parse("1970-01-31T00:00")), 0.0)
        assertEquals(-1.0, field(MONTH).encode(LocalDateTime.parse("1969-12-31T00:00")), 0.0)
        assertEquals(0.0, field(DATE).encode(LocalDateTime.parse("1970-01-01T22:30")), 0.0)
        assertEquals(47655876.0, field(TIME).encode(local), 0.0)
    }

    @Test fun stepBoundsAndOvernightLimits() {
        val time = field(TIME, 22 * 3600000.0, 2 * 3600000.0, 300000.0)
        assertTrue(time.permits(3600000.0))
        assertFalse(time.permits(3601000.0))
        assertFalse(time.permits(8 * 3600000.0))
        assertFalse(time.permits(Double.POSITIVE_INFINITY))
        val date = field(DATE, 0.0, 10 * Calendar.DAY, 2 * Calendar.DAY)
        assertFalse(date.permits(Calendar.DAY))
        assertTrue(date.permits(10 * Calendar.DAY))
        assertFalse(date.permits(12 * Calendar.DAY))
    }

    @Test fun invalidColourAndLateDelivery() {
        val values = mutableListOf<Double?>()
        val colour = PageField.Colour(-1, emptyList()) { values.add(it) }
        assertFalse(colour.choose(0.0))
        assertTrue(colour.choose(-1.0))
        assertFalse(colour.cancel())
        val calendar = field(DATE) { values.add(it) }
        val host = BrowserPrompt.picker(calendar)
        host.invalidate()
        assertFalse(calendar.choose(0.0))
        val clear = field(DATE) { values.add(it) }
        assertTrue(clear.choose(Double.NaN))
        val cancel = field(TIME) { values.add(it) }
        BrowserPrompt.picker(cancel).answer(null, false)
        assertEquals(listOf(-1.0, Double.NaN, null), values)
    }
}
