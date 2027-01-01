package silverpoetry.rainium.design

import org.junit.Assert.*
import org.junit.Test

class GlassSoftnessTest {
    @Test fun diffusionIsContinuousAndOnlyMenusHaveAMinimum() {
        assertEquals(0f, glassBlurDp(0f), 0f)
        assertTrue(glassBlurDp(0f, popup = true) > 0f)
        for (popup in listOf(false, true)) {
            val levels = (0..100).map { glassBlurDp(it / 100f, popup) }
            assertTrue(levels.zipWithNext().all { (a, b) -> b > a && b - a < .3f })
            assertEquals(levels.first(), glassBlurDp(-1f, popup))
            assertEquals(levels.last(), glassBlurDp(2f, popup))
        }
    }
}
