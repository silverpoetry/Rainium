package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class WebAppearanceTest {
    @Test fun nativePreferenceAndAutoDarkeningAreIndependent() {
        for (automatic in listOf(true, false)) for (night in listOf(true, false)) {
            val appearance = WebAppearance(night, automatic)
            assertEquals(automatic, appearance.adapt(SiteRule.INHERIT))
            assertEquals(night && automatic, appearance.shouldDarken(SiteRule.INHERIT))
            assertFalse(appearance.shouldDarken(SiteRule.BLOCK))
            assertEquals(night, appearance.shouldDarken(SiteRule.ALLOW))
            assertEquals(night, appearance.night)
        }
    }
}
