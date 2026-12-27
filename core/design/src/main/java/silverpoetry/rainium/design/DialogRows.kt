package silverpoetry.rainium.design

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.RadioButtonLocation
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.preference.RadioButtonPreferenceDefaults

/** Only the check mark carries the selection color. The whole row remains a
 * single target. An optional adjacent action (e.g. forget folder) stays separate. */
@Composable
fun DialogChoice(
    title: String, checked: Boolean, summary: String? = null, enabled: Boolean = true,
    onClick: () -> Unit,
) {
    if (LocalMiuix.current) {
        RadioButtonPreference(
            title = title, summary = summary, selected = checked, onClick = onClick, enabled = enabled,
            modifier = Modifier.fillMaxWidth().semantics { selected = checked },
            radioButtonLocation = RadioButtonLocation.End,
            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            colors = RadioButtonPreferenceDefaults.radioButtonPreferenceColors(
                selectedTitleColor = BasicComponentDefaults.titleColor(),
                selectedSummaryColor = BasicComponentDefaults.summaryColor(),
            ),
        )
    } else {
        val colors = MaterialTheme.colorScheme
        Row(Modifier.fillMaxWidth().selectable(checked, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall,
                    color = if (enabled) colors.onSurface else colors.onSurfaceVariant)
                if (summary != null) Text(summary, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            RadioButton(checked, onClick = null, enabled = enabled)
        }
    }
}

/** Navigation in a modal body is secondary to its submit action. */
@Composable
fun DialogLink(title: String, icon: ImageVector, enabled: Boolean = true, onClick: () -> Unit) {
    if (LocalMiuix.current) {
        val tint = MaterialTheme.colorScheme.onSurface
        ArrowPreference(
            title = title, enabled = enabled, onClick = onClick,
            startAction = { Icon(icon, null, Modifier.size(22.dp), tint = if (enabled) tint else tint.copy(alpha = .38f)) },
            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 15.dp),
        )
    } else {
        TextButton(onClick = onClick, enabled = enabled) {
            Icon(icon, null)
            Spacer(Modifier.width(10.dp))
            Text(title)
        }
    }
}
