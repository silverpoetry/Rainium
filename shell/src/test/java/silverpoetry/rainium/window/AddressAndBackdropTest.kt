package silverpoetry.rainium.window

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.BrowserOption
import silverpoetry.rainium.browser.WindowLayout

class AddressAndBackdropTest {
    @Test fun tabCounterKeepsSmallValuesAndBoundsLongLabels() {
        for (count in listOf(0, 1, 8, 9, 10, 11, 42, 99)) {
            assertEquals(count.toString(), tabCountLabel(count))
        }
        for (count in listOf(100, 999, Int.MAX_VALUE)) assertEquals("99+", tabCountLabel(count))
    }

    @Test fun footerFollowsToolbarPlacementNotScreenWidthOrGlass() {
        for (width in listOf(390f, 1040f)) {
            for (bottom in listOf(true, false)) {
                val window = WindowLayout.resolve(width, 720f) {
                    when (it) {
                        BrowserOption.MIUIX -> true
                        BrowserOption.WIDE_BOTTOM -> bottom
                        BrowserOption.COMPACT_TOP -> !bottom
                        else -> false
                    }
                }
                val page = PageEdge(null, null)
                for (fixed in listOf(false, true)) for (separate in listOf(false, true)) {
                    val edge = page.copy(fixedBottom = fixed, separateScroller = separate)
                    val layer = window.toolbarBackdrop(false, false, edge.reserveBottom)
                    assertEquals(bottom && (fixed || separate), layer.holdsDockOpen(window.floating, edge))
                }
            }
        }
    }

    @Test fun reservedTabletRailNeverUsesAWebOrBottomCapture() {
        for (width in listOf(390f, 1040f)) {
            val top = WindowLayout.resolve(width, 720f) {
                it == BrowserOption.MIUIX || it == BrowserOption.COMPACT_TOP
            }
            for (footer in listOf(false, true)) {
                assertEquals(ToolbarBackdrop.TOP_RAIL, top.toolbarBackdrop(false, false, footer))
                assertEquals(ToolbarBackdrop.CONTENT, top.toolbarBackdrop(false, true, footer))
                assertEquals(ToolbarBackdrop.CONTENT, top.toolbarBackdrop(true, false, footer))
            }
        }
        val fixed = WindowLayout.resolve(1040f, 720f) { false }
        assertEquals(ToolbarBackdrop.NONE, fixed.toolbarBackdrop(false, false, true))
        val dock = WindowLayout.resolve(390f, 720f) { it == BrowserOption.MIUIX }
        assertEquals(ToolbarBackdrop.FOOTER, dock.toolbarBackdrop(false, true, true))
        assertEquals(ToolbarBackdrop.CONTENT, dock.toolbarBackdrop(false, false, false))
    }

    @Test fun lightRailFallbackUsesTheSurfaceAndDarkRailsKeepTheirContrast() {
        val light = androidx.compose.material3.lightColorScheme()
        assertEquals(light.surface, light.tabletControl)
        val dark = androidx.compose.material3.darkColorScheme()
        assertEquals(dark.surfaceContainer, dark.tabletControl)
        assertEquals(PrivateBrowserColors.surfaceContainer, PrivateBrowserColors.tabletControl)
    }

    @Test fun changingSuggestionHeightOrReversingTheKeyboardKeepsTheSameFieldAnchor() {
        val top = 560
        val field = 60
        for (edge in listOf(980, 720, 620, 610, 520, 285, 520, 610, 620, 980)) {
            val expected = minOf(top, edge - field)
            for (panel in listOf(field, 185, 364)) {
                val above = addressPanelY(top, true, field, panel, edge)
                assertEquals(expected, above + panel - field)
                assertEquals(expected, addressPanelY(top, false, field, panel, edge))
                assertEquals(edge, addressPanelY(null, false, field, panel, edge) + panel)
            }
        }
    }

    @Test fun shortPanesCanClipResultsWhileTheFieldRemainsVisible() {
        assertEquals(-180, addressPanelY(null, false, 60, 300, 120))
        assertEquals(-180, addressPanelY(200, true, 60, 300, 120))
        assertEquals(0, addressPanelY(0, false, 52, 300, 120))
    }

    @Test fun nativeCropExcludesTheReservedViewportOnceOnFractionalDensities() {
        val dock = checkNotNull(pageBandCrop(1080, 2340, 2.75f, bottomInset = 40, siteInset = 205, full = false))
        assertEquals(PageBandCrop(1671, 464, 393, 169, false), dock)
        assertEquals(464, dock.bottomPixels)
        val menu = checkNotNull(pageBandCrop(1080, 2340, 2.75f, bottomInset = 40, siteInset = 205, full = true))
        assertEquals(PageBandCrop(0, 2135, 262, 518, true), menu)
        assertEquals(0, menu.bottomPixels)
    }

    @Test fun topGlassUsesOnlyTheUpperStripAndNeverTheCoverProbe() {
        val crop = checkNotNull(pageBandCrop(2240, 1400, 2f, 80, 48, false, 105))
        assertEquals(0, crop.top)
        assertEquals(217, crop.depth)
        assertEquals(-217, crop.bottomPixels)
        assertTrue(crop.rows <= 192)
        val short = checkNotNull(pageBandCrop(300, 21, 2f, 0, 19, false, 105))
        assertEquals(-2, short.bottomPixels)
        val popup = checkNotNull(pageBandCrop(2240, 1400, 2f, 80, 48, true, 105))
        assertEquals(0, popup.bottomPixels)
        assertEquals(1352, popup.depth)
        assertTrue(checkNotNull(pageBandCrop(2240, 1400, 2f, 80, 48, false)).bottomPixels > 0)
    }

    @Test fun liquidDockKeepsTheSameNativeCropAtHigherSamplingResolution() {
        for (top in listOf(0, 100)) {
            val ordinary = checkNotNull(pageBandCrop(1080, 2340, 2.75f, 40, 205, false, top))
            val clear = checkNotNull(pageBandCrop(1080, 2340, 2.75f, 40, 205, false, top, detailedStrip = true))
            assertEquals(ordinary, clear.copy(columns = ordinary.columns, rows = ordinary.rows))
            assertTrue(clear.columns > ordinary.columns)
            assertTrue(clear.rows > ordinary.rows)
        }
        val wide = checkNotNull(pageBandCrop(8192, 2340, 4f, 180, 0, false, detailedStrip = true))
        assertEquals(960, wide.columns)
        assertEquals(288, wide.rows)
        val popup = checkNotNull(pageBandCrop(1080, 2340, 2.75f, 40, 205, true))
        val focused = checkNotNull(pageBandCrop(1080, 2340, 2.75f, 40, 205, true, detailedStrip = true))
        assertEquals(popup.depth, focused.depth)
        assertTrue(focused.columns in (popup.columns + 1)..696 && focused.rows in (popup.rows + 1)..832)
    }

    @Test fun onlyPopupsMayUseTheLargerCaptureBudget() {
        for (full in listOf(true, false)) {
            assertNull(pageBandCrop(1080, 200, 3f, 60, 200, full))
            for (height in listOf(202, 350, 2400, 8192)) {
                val crop = checkNotNull(pageBandCrop(8192, height, 2f, 120, 200, full))
                assertTrue(crop.top >= 0)
                assertEquals(height - 200, crop.top + crop.depth)
                assertEquals(696, crop.columns)
                assertTrue(crop.rows in 1..(if (full) 832 else 192))
                if (!full) assertTrue(crop.bottomPixels in 1..428)
            }
        }
    }
}
