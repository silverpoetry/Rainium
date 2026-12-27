package silverpoetry.rainium.design

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

/** Plain arrows still navigate focus. Alt+arrows move the focused item through
 * the same insertion path as a drag. Attach this before its clickable node. */
@Composable
fun Modifier.reorderKeys(vertical: Boolean, move: (Int) -> Boolean): Modifier {
    val forward = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    return onKeyEvent { key ->
        if (!key.isAltPressed || key.isCtrlPressed || key.isMetaPressed || key.isShiftPressed) return@onKeyEvent false
        val step = if (vertical) when (key.key) {
            Key.DirectionUp -> -1
            Key.DirectionDown -> 1
            else -> return@onKeyEvent false
        } else when (key.key) {
            Key.DirectionLeft -> -forward
            Key.DirectionRight -> forward
            else -> return@onKeyEvent false
        }
        if (key.type == KeyEventType.KeyDown) move(step)
        true
    }
}
