package silverpoetry.rainium.browser

import silverpoetry.rainium.browser.BrowserCommand.*

/**
 * Temporary history controls for the live bar. Never pass these cells to the
 * editor or persistence. A separately placed Forward keeps its user's location.
 */
class HistoryPair private constructor(
    val cells: List<ToolbarFit.Cell>,
    val inserted: Boolean,
) {
    companion object {
        const val BUTTON = 48
        private const val MIN_HOST = 48

        fun forBar(fit: ToolbarFit): HistoryPair? {
            val cells = fit.cells
            val back = cells.indexOfFirst { it.command == BACK }
            if (back < 0) return null
            val zone = cells[back].zone
            if (zone != null && zone != DockZone.NAVIGATION) return null
            val forward = cells.indexOfFirst { it.command == FORWARD }
            if (forward >= 0) {
                if (forward != back + 1 || cells[forward].zone != zone) return null
                return HistoryPair(cells, inserted = false)
            }
            // Respect explicit overflow, and leave the editing model intact.
            if (fit.hidden.any { it.command == FORWARD }) return null
            val top = fit.tabletBar
            if (top != null && top.beforeAddress < BUTTON + TabletBar.GAP) return null
            // Only borrow from the address label. Its own touch target and all
            // existing actions (including custom Home and pins) stay reachable.
            if (top == null && fit.addressDp - BUTTON < MIN_HOST) return null
            val projected = cells.toMutableList()
            projected.add(back + 1, ToolbarFit.Cell(-1, FORWARD, zone))
            return HistoryPair(projected, inserted = true)
        }
    }
}
