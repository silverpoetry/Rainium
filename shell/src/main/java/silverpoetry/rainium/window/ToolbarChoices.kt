package silverpoetry.rainium.window

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.BrowserCommand

@Composable
internal fun AvailableCommands(available: List<BrowserCommand>, enabled: Boolean,
    selected: BrowserCommand? = null, add: (BrowserCommand) -> Unit) {
    val cell = maxOf(70.dp, minimumToolWidth())
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        val columns = ((maxWidth + 6.dp) / (cell + 6.dp)).toInt().coerceIn(1, 5)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (row in available.chunked(columns)) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (command in row) key(command) {
                        CommandTile(command, command.menuLabel, enabled, highlighted = false,
                            Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp))
                                .clickable(enabled = enabled) { add(command) }, selected = command == selected,
                            lines = if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.2f) 2 else 1)
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}
