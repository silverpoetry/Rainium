package silverpoetry.rainium.window

import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.ViewportEdges

class FooterAppearanceTest {
    private val light = 0xfffafafa.toInt()
    private val dark = 0xff121212.toInt()
    private val day = ViewportEdges(light, light, true)
    private val night = ViewportEdges(dark, dark, true)

    @Test fun rapidDarkAndLightPaintsDoNotAlternateTheFooterOrBlockTheHeader() {
        val footer = FooterAppearance()
        for (frame in 0..48) {
            val next = if (frame % 2 == 0) day else night
            val result = footer.update(next, frame * 115L)
            assertEquals(light, result.bottom!!.toArgb())
            assertEquals(next.top, result.top!!.toArgb())
            assertTrue(result.fixedBottom)
        }
    }

    @Test fun confirmedChangesSwitchFillAndAttachmentTogether() {
        val footer = FooterAppearance()
        val free = night.copy(fixedBottom = false)
        assertTrue(footer.update(day, 0).fixedBottom)
        for (at in listOf(10L, 62L, 114L, 166L)) {
            assertTrue(footer.update(free, at).fixedBottom)
            assertTrue(footer.pending)
        }
        val result = footer.update(free, 218)
        assertFalse(result.fixedBottom)
        assertEquals(dark, result.bottom!!.toArgb())
        assertFalse(footer.pending)
        assertEquals(light, FooterAppearance().update(day, 220).bottom!!.toArgb())
    }

    @Test fun sparseOrInterruptedReadsDoNotConfirmAnOldCandidate() {
        val footer = FooterAppearance()
        footer.update(day, 0)
        footer.update(night, 12)
        assertEquals(light, footer.update(night, 900).bottom!!.toArgb())
        footer.update(night, 1040)
        footer.interrupt()
        assertEquals(light, footer.update(night, 1110).bottom!!.toArgb())
    }
}
