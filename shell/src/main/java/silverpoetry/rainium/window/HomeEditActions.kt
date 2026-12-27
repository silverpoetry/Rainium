package silverpoetry.rainium.window

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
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
    Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
        BoxWithConstraints(Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = 6.dp)) {
            val label = with(LocalDensity.current) { MaterialTheme.typography.labelLarge.fontSize.toDp() * 2 }
            val cell = maxOf(48.dp, label + 10.dp)
            val button = maxOf(76.dp, label + 30.dp)
            val compact = maxWidth < cell * 4 + button
            val iconsOnly = compact && maxWidth < 96.dp + cell * 3
            val noPadding = PaddingValues(0.dp)
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                if (compact) {
                    IconButton(onClick = cancel, enabled = enabled) { Icon(Icons.Outlined.Close, "取消") }
                } else {
                    TextButton(onClick = cancel, enabled = enabled, modifier = Modifier.width(cell),
                        contentPadding = noPadding) { Text("取消", maxLines = 1) }
                }
                tools(iconsOnly)
                if (compact) {
                    IconButton(onClick = apply, enabled = enabled) { Icon(Icons.Outlined.Check, done) }
                } else {
                    Button(onClick = apply, enabled = enabled, modifier = Modifier.width(button),
                        contentPadding = noPadding) { Text(done, maxLines = 1) }
                }
            }
        }
    }
}
