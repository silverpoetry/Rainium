package silverpoetry.rainium.design

import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.ScrollAxisRange
import org.junit.Assert.*
import org.junit.Test

class ScrollSemanticsTest {
    @Test fun providerGetsExactPositionEvenBetweenNotifications() {
        val position = mutableFloatStateOf(1f)
        val maximum = mutableFloatStateOf(10f)
        val active = mutableStateOf(true)
        val tick = mutableIntStateOf(0)
        val axis = ScrollAxisRange({ position.floatValue }, { maximum.floatValue }, true)
            .observingScroll({ active.value }) { tick.intValue }
        val reads = mutableSetOf<Any>()
        fun query(): Float {
            reads.clear()
            return Snapshot.observe({ reads.add(it) }, null) { axis.value() }
        }

        assertTrue(axis.reverseScrolling)
        assertEquals(1f, query(), 0f)
        assertTrue(active in reads && tick in reads)
        assertFalse(position in reads)
        position.floatValue = 3.25f
        maximum.floatValue = 11f
        assertEquals(3.25f, query(), 0f)
        assertEquals(11f, axis.maxValue(), 0f)
        active.value = false
        assertEquals(3.25f, query(), 0f)
        assertTrue(position in reads && tick !in reads)
    }

    @Test fun nativeFocusAndShortOrCancelledScrollKeepOriginalAxis() {
        var active = false
        var position = 0f
        var reads = 0
        val axis = ScrollAxisRange({ position }, { 100f })
            .observingScroll({ active }) { reads++ }
        assertFalse(axis.reverseScrolling)
        assertEquals(0f, axis.value(), 0f)
        active = true
        position = 34.5f
        assertEquals(34.5f, axis.value(), 0f)
        active = false
        position = 0f
        assertEquals(0f, axis.value(), 0f)
        assertEquals(1, reads)
    }

    @Test fun bothLinesReachAndroidInTheSameTextEntry() {
        assertEquals("文章\nexample.org", accessibleText("文章", "example.org"))
        assertEquals("网页", accessibleText("网页", ""))
        assertEquals("example.org", accessibleText("", "example.org"))
        assertEquals("网站", accessibleText("网站", "网站"))
    }
}
