package silverpoetry.rainium.browser

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Geometry shared by the tablet toolbar and its in-place editor. The add-tab
 * control comes from the tab strip, never from a saved or invented tool slot. */
data class TabletBar(
    val leading: Int,
    val trailing: Int,
    val beforeAddress: Int,
    val afterAddress: Int,
    val addressWidth: Int,
    val hostWidth: Int,
    val editingWidth: Int,
    val newTab: Boolean,
) {
    companion object {
        const val GAP = 8

        internal fun place(width: Int, cells: List<ToolbarFit.Cell>, pinCount: Int): TabletBar {
            val leading = cells.count { it.zone == DockZone.NAVIGATION } * 48
            val actions = cells.count { it.zone == DockZone.TOOLS } * 48
            val tools = (cells.count { it.zone == DockZone.PAGE } - 1 + pinCount) * 48
            val minimum = 88 + tools
            // Never displace a saved tool or shrink the host to add a second
            // shortcut. Long-pressing the tab counter also opens a new tab.
            val add = cells.none { it.command == BrowserCommand.NEW_TAB } &&
                width - leading - actions - 2 * GAP >= 160 + tools + 48
            val trailing = actions + if (add) 48 else 0
            val left = leading + if (leading > 0) GAP else 0
            val right = trailing + if (trailing > 0) GAP else 0
            val room = (width - left - right).coerceAtLeast(0)
            val centered = (width - 2 * max(left, right)).coerceAtLeast(0)
            val limit = min(room, max(centered, minimum))
            val address = (width * .42f).roundToInt().coerceIn(min(160 + tools, limit), min(max(560, 160 + tools), limit))
            val start = ((width - address) / 2).coerceIn(left, max(left, width - right - address))
            val focus = min(centered, (width * .61f).roundToInt().coerceIn(396, 736))
            return TabletBar(leading, trailing, start - leading,
                (width - start - address - trailing).coerceAtLeast(0), address, address - tools, max(address, focus), add)
        }
    }
}
