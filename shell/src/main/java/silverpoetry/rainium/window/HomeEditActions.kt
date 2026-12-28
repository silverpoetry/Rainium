package silverpoetry.rainium.window

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import silverpoetry.rainium.design.FloatingIcon
import silverpoetry.rainium.design.FloatingSurface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Editing and framing occupy the same space as the regular navigation row.
 * Keep both exit actions reachable. Never hide a tool behind horizontal scrolling. */
@Composable
internal fun HomeEditActions(
    height: Dp, enabled: Boolean, done: String, cancel: () -> Unit, apply: () -> Unit,
    tools: @Composable RowScope.(iconsOnly: Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
        BoxWithConstraints(Modifier.widthIn(max = 564.dp).fillMaxWidth().padding(horizontal = 10.dp)) {
            val compact = maxWidth < 320.dp || LocalDensity.current.fontScale > 1.25f
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FloatingIcon(cancel, enabled = enabled) { Icon(Icons.Outlined.Close, "取消") }
                FloatingSurface(Modifier.weight(1f).height(48.dp), colors.surface) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically) { tools(compact) }
                }
                FilledIconButton(apply, Modifier.size(48.dp), enabled = enabled) {
                    Icon(Icons.Outlined.Check, done)
                }
            }
        }
    }
}
