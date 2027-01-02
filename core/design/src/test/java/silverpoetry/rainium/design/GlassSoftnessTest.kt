package silverpoetry.rainium.design

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.design.liquid.liquidSurfaceTint

class GlassSoftnessTest {
    @Test fun diffusionIsContinuousAndOnlyMenusHaveAMinimum() {
        assertEquals(0f, glassBlurDp(0f), 0f)
        assertTrue(glassBlurDp(0f, popup = true) > 0f)
        assertEquals(2f, glassBlurDp(.55f), .01f)
        assertEquals(4f, glassBlurDp(.55f, popup = true), .01f)
        assertTrue(glassBlurDp(.75f) > 3.5f)
        for (popup in listOf(false, true)) {
            val levels = (0..100).map { glassBlurDp(it / 100f, popup) }
            assertTrue(levels.zipWithNext().all { (a, b) -> b > a && b - a < .3f })
            assertEquals(levels.first(), glassBlurDp(-1f, popup))
            assertEquals(levels.last(), glassBlurDp(2f, popup))
        }
    }

    @Test fun liquidSurfaceTintAndFloatingControlColorStayUnifiedAcrossBarsAndSearch() {
        assertEquals(Color(0xFF121212).copy(alpha = 0.63f), liquidSurfaceTint(dark = true, popup = false))
        assertEquals(Color(0xFFFAFAFA).copy(alpha = 0.63f), liquidSurfaceTint(dark = false, popup = false))
        assertEquals(Color(0xFF121212).copy(alpha = 0.78f), liquidSurfaceTint(dark = true, popup = true))
        assertEquals(Color(0xFFFAFAFA).copy(alpha = 0.78f), liquidSurfaceTint(dark = false, popup = true))

        val light = lightColorScheme(surface = Color.White, surfaceContainer = Color(0xFFEFEFEF))
        val dark = darkColorScheme(surface = Color(0xFF1C1C1E), surfaceContainer = Color(0xFF2C2C2E))
        assertEquals(Color.White, light.floatingControlColor)
        assertEquals(Color(0xFF2C2C2E), dark.floatingControlColor)
    }
}
