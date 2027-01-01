package silverpoetry.rainium.design

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.preference.ArrowPreference

/** One selectable row owns the whole target and the radio semantics. */
@Composable
fun DialogChoice(
    title: String, checked: Boolean, summary: String? = null, enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Row(Modifier.fillMaxWidth().selectable(checked, enabled = enabled, role = Role.RadioButton, onClick = onClick)
        .heightIn(min = 54.dp).padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = if (LocalMiuix.current) type.bodyLarge else type.titleSmall,
                color = if (enabled) colors.onSurface else colors.onSurfaceVariant)
            if (!summary.isNullOrBlank()) Text(summary, style = type.bodyMedium, color = colors.onSurfaceVariant)
        }
        BrowserRadioButton(checked, onClick = null, enabled = enabled)
    }
}

/** Navigation in a modal body is secondary to its submit action. */
@Composable
fun DialogLink(title: String, icon: ImageVector, enabled: Boolean = true, summary: String? = null,
    onClick: () -> Unit) {
    if (LocalMiuix.current) {
        val tint = MaterialTheme.colorScheme.onSurface
        ArrowPreference(
            title = title, summary = summary, enabled = enabled, onClick = onClick,
            startAction = { Icon(icon, null, Modifier.size(22.dp), tint = if (enabled) tint else tint.copy(alpha = .38f)) },
            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 15.dp),
        )
    } else {
        val colors = MaterialTheme.colorScheme
        val ink = if (enabled) colors.onSurface else colors.onSurfaceVariant
        Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = ink)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = ink)
                if (summary != null) Text(summary, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun SheetSectionLabel(text: String) {
    Text(text, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 8.dp)
        .semantics { heading() }, style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}
