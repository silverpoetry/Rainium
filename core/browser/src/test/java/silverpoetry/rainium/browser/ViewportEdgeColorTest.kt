package silverpoetry.rainium.browser

import org.junit.Assert.assertEquals
import org.junit.Test

class ViewportEdgeColorTest {
    private val page = 0xfff8f9fa.toInt()
    private val header = 0xff225498.toInt()

    @Test fun ordinaryScrollingContentNeverChangesTheCanvasColor() {
        for (color in listOf(header, 0xff390897.toInt(), 0xffffffff.toInt())) {
            assertEquals(page, ViewportEdgeColor.resolve(page, color, attached = false))
        }
    }

    @Test fun attachingAndDetachingUsesTheCurrentDocumentOnly() {
        assertEquals(header, ViewportEdgeColor.resolve(page, header, attached = true))
        assertEquals(page, ViewportEdgeColor.resolve(page, header, attached = false))
        assertEquals(header, ViewportEdgeColor.resolve(header, 0x00ffffff, attached = true))
    }

    @Test fun solidThresholdIsThreeQuartersOfTheFullAlphaRange() {
        assertEquals(0xff404040.toInt(), ViewportEdgeColor.resolve(0xffffffff.toInt(), 0xbf000000.toInt(), true))
        assertEquals(header, ViewportEdgeColor.resolve(page, 0xc0225498.toInt(), true))
    }

    @Test fun translucentContainerBlendsStraightChannelsOverTheDocument() {
        assertEquals(0xff8f7f4f.toInt(), ViewportEdgeColor.resolve(0xff20ff80.toInt(), 0x80ff0020.toInt(), true))
    }
}
