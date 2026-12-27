package silverpoetry.rainium.chromium

import silverpoetry.rainium.browser.IconOrigin
import silverpoetry.rainium.browser.TabInfo

/** Only a tint survives a visit to home or a temporary tab switch. No page
 * images, geometry or cross-tab fallback, including between private tabs. */
internal class SourceTopColors {
    private data class Tint(val origin: IconOrigin, val color: Int)
    private val byTab = mutableMapOf<TabInfo, Tint>()

    fun put(tab: TabInfo, origin: IconOrigin?, color: Int) {
        if (origin != null) byTab[tab] = Tint(origin, color)
    }

    fun get(tab: TabInfo, origin: IconOrigin?): Int? = byTab[tab]?.takeIf { it.origin == origin }?.color

    fun retain(open: Collection<TabInfo>) {
        if (byTab.isNotEmpty()) byTab.keys.retainAll(open.toSet())
    }

    fun clear() = byTab.clear()
}
