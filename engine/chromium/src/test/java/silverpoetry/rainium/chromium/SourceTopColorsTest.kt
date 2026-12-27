package silverpoetry.rainium.chromium

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.BrowsingMode
import silverpoetry.rainium.browser.IconOrigin
import silverpoetry.rainium.browser.TabId
import silverpoetry.rainium.browser.TabInfo

class SourceTopColorsTest {
    private val colors = SourceTopColors()
    private val tab = TabInfo(TabId(), BrowsingMode.REGULAR)
    private val site = requireNotNull(IconOrigin.from("https://example.org:8443/article"))
    private val teal = 0xff22424a.toInt()

    @Test fun homeNeverSuppliesAnOriginButReopeningInTheSameTabCanReuseTheColor() {
        colors.put(tab, site, teal)
        assertNull(colors.get(tab, null))
        assertEquals(teal, colors.get(tab, IconOrigin.from("https://example.org:8443/other")))
        assertNull(colors.get(tab, IconOrigin.from("https://example.org/other")))
        assertNull(colors.get(tab, IconOrigin.from("https://other.example.org:8443/")))
    }

    @Test fun closingTheTabOrWindowAndSwitchingProfilesCannotExposeTheTint() {
        val other = TabInfo(TabId(), BrowsingMode.REGULAR)
        val privateTab = TabInfo(TabId(), BrowsingMode.PRIVATE)
        colors.put(tab, site, teal)
        assertNull(colors.get(other, site))
        assertNull(colors.get(privateTab, site))
        colors.put(privateTab, site, -1)
        colors.retain(listOf(other, tab))
        assertNull(colors.get(privateTab, site))
        assertEquals(teal, colors.get(tab, site))
        colors.clear()
        assertNull(colors.get(tab, site))
    }
}
