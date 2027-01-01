package silverpoetry.rainium.local

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.BrowserOption
import silverpoetry.rainium.browser.GlassSoftness

class GlassOptionsTest {
    private val old = BrowserOption.STRONG_GLASS_BLUR
    private val key = GlassSoftness.KEY

    @Test fun preservesOldSwitchUntilAnExplicitSliderValueExists() {
        assertEquals(GlassSoftness.DEFAULT, GlassSoftness.read(emptyMap<String, Any>()))
        val legacy = mapOf(old.key to true)
        assertEquals(GlassSoftness.STRONG, GlassSoftness.read(legacy))
        assertEquals(true, SavedOptions.snapshot(legacy).flags[old])
        assertNull(SavedOptions.snapshot(legacy).softness)
        for (n in listOf(-1, 0, 27, 55, 100, 110)) {
            val values = legacy + (key to n)
            val snapshot = SavedOptions.snapshot(values)
            assertEquals(n.coerceIn(0, 100), snapshot.softness)
            assertEquals(snapshot.softness, GlassSoftness.read(values))
            assertFalse(snapshot.flags.containsKey(old))
            val rollback = SavedOptions.snapshot(values, includeDefaults = false)
            assertEquals(true, rollback.flags[old])
            assertEquals(snapshot.softness, rollback.softness)
        }
    }
}
