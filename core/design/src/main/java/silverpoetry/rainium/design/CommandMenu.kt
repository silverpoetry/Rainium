package silverpoetry.rainium.design

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.glass.GlassPopupItem

@Composable
internal fun MaterialCommandMenu(expanded: Boolean, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = dismiss,
        modifier = Modifier.widthIn(min = 208.dp, max = 288.dp),
        shape = RoundedCornerShape(22.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        shadowElevation = 5.dp,
        tonalElevation = 0.dp,
        content = content,
    )
}

@Composable
fun CommandItem(
    label: String,
    icon: ImageVector,
    enabled: Boolean = true,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    if (LocalMiuix.current) {
        GlassPopupItem(
            text = label, icon = icon,
            enabled = enabled, onClick = onClick,
            contentColor = if (destructive) colors.error else colors.onSurface,
            modifier = Modifier.heightIn(min = 48.dp).semantics { role = Role.Button },
        )
        return
    }
    DropdownMenuItem(
        text = { Text(label, style = MaterialTheme.typography.bodyLarge) },
        leadingIcon = { Icon(icon, null, Modifier.size(22.dp)) },
        modifier = Modifier.padding(horizontal = 6.dp).clip(RoundedCornerShape(14.dp)).heightIn(min = 48.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        colors = MenuDefaults.itemColors(
            textColor = if (destructive) colors.error else colors.onSurface,
            leadingIconColor = if (destructive) colors.error else colors.onSurfaceVariant,
        ),
        enabled = enabled,
        onClick = onClick,
    )
}

@Composable
fun CommandChoice(label: String, checked: Boolean, onClick: () -> Unit) {
    if (LocalMiuix.current) {
        GlassPopupItem(label, onClick, selected = checked,
            modifier = Modifier.heightIn(min = 48.dp).semantics { role = Role.RadioButton; selected = checked })
        return
    }
    DropdownMenuItem(
        text = { Text(label, style = MaterialTheme.typography.bodyLarge) },
        leadingIcon = { RadioButton(checked, null, modifier = Modifier.size(22.dp)) },
        modifier = Modifier.padding(horizontal = 6.dp).clip(RoundedCornerShape(14.dp)).heightIn(min = 48.dp)
            .semantics { role = Role.RadioButton; selected = checked },
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        onClick = onClick,
    )
}

@Composable
fun CommandDivider() {
    if (LocalMiuix.current) {
        HorizontalDivider(Modifier.padding(horizontal = 20.dp, vertical = 7.dp),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .12f))
        return
    }
    HorizontalDivider(Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .55f))
}
