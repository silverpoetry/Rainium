package silverpoetry.rainium.window

import androidx.compose.foundation.clickable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import silverpoetry.rainium.design.ReorderSlots
import silverpoetry.rainium.design.reorderSlot
import silverpoetry.rainium.design.reorderKeys

/** Short click opens the item; only a sustained press owns a tile drag. */
@Composable
internal fun Modifier.tileControl(
    index: Int, drag: ReorderSlots, move: ((Int, Int) -> Unit)?, enabled: Boolean = true,
    onWallpaper: Boolean = false, keyboard: Boolean = true, click: () -> Unit,
): Modifier {
    val keys = if (move == null || !enabled || !keyboard) this else reorderKeys(vertical = drag.vertical) { step ->
        drag.insert(index, index + step, move)
    }
    val tap = keys.clickable(enabled = enabled) { if (drag.source < 0) click() }
    if (move == null) return tap
    return tap.reorderSlot(index, drag, longPress = true, enabled, move,
        marker = if (onWallpaper) Color.White else MaterialTheme.colorScheme.primary).semantics {
        if (enabled && !drag.motion.active) customActions = buildList {
            if (index > 0) add(CustomAccessibilityAction("前移") { drag.insert(index, index - 1, move) })
            if (index + 1 < drag.motion.count) add(CustomAccessibilityAction("后移") { drag.insert(index, index + 1, move) })
        }
    }
}
