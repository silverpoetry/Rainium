package silverpoetry.rainium.design

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.CardDefaults as MiuixCards
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator as MiuixProgress
import top.yukonga.miuix.kmp.basic.RadioButton as MiuixRadio
import top.yukonga.miuix.kmp.basic.Switch as MiuixSwitch
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtons
import top.yukonga.miuix.kmp.basic.Checkbox as MiuixCheckbox
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * One read-only label for one target. Apply after clickable/toggleable. Keep every
 * independent action, editable field, link or progress indicator outside this subtree.
 * Android exposes only the first entry of SemanticsProperties.Text on a virtual node.
 */
@Composable
fun Modifier.readOnlyLabel(title: String, detail: String): Modifier {
    val label = remember(title, detail) { AnnotatedString(accessibleText(title, detail)) }
    return clearAndSetSemantics { text = label }
}

internal fun accessibleText(title: String, detail: String): String = when {
    title.isBlank() -> detail
    detail.isBlank() || detail == title -> title
    else -> "$title\n$detail"
}

/** Put the name on the focusable target. Draw the glyph without a second image label. */
@Composable
fun NamedIconButton(
    label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    icon: @Composable () -> Unit,
) {
    IconButton(onClick, modifier.semantics { contentDescription = label }, enabled = enabled, content = icon)
}

@Composable
fun CategoryChip(label: String, selected: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true,
    onClick: () -> Unit) {
    if (!LocalMiuix.current) {
        FilterChip(selected, onClick, modifier = modifier, enabled = enabled, label = {
            Text(label, Modifier.widthIn(max = 180.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        })
        return
    }
    val colors = MaterialTheme.colorScheme
    CategoryPill(onClick, modifier.semantics { this.selected = selected }, selected, enabled) {
        Text(label, color = if (selected) colors.onPrimary else colors.onSurfaceVariant,
            style = MiuixTheme.textStyles.body2, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun CategoryFolderButton(onClick: () -> Unit) {
    CategoryPill(onClick) {
        Icon(Icons.Outlined.Folder, "选择书签分类", Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun CategoryPill(
    onClick: () -> Unit, modifier: Modifier = Modifier, selected: Boolean = false, enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    // Only the pinned row has a header source. Inline and editing chips
    // retain their solid surface, as does the active accent.
    val floating = !selected && LocalHeaderSource.current != null
    val face = if (floating) modifier.headerControl() else modifier
    MiuixButton(onClick, face.widthIn(max = 212.dp), enabled = enabled,
        cornerRadius = 24.dp, minHeight = 40.dp, minWidth = 60.dp,
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 7.dp),
        colors = MiuixButtons.buttonColors(color = when {
            selected -> colors.primary
            floating -> androidx.compose.ui.graphics.Color.Transparent
            else -> colors.surface
        }),
        content = content)
}

@Composable
fun BrowserCheckbox(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier,
    enabled: Boolean = true) {
    if (!LocalMiuix.current) Checkbox(checked, onCheckedChange, modifier, enabled)
    else MiuixCheckbox(ToggleableState(checked), onClick = onCheckedChange?.let { { it(!checked) } },
        modifier = modifier, enabled = enabled)
}

@Composable
fun BrowserRadioButton(selected: Boolean, onClick: (() -> Unit)?, enabled: Boolean = true) {
    if (!LocalMiuix.current) {
        RadioButton(selected, onClick, enabled = enabled)
    } else if (onClick != null) {
        MiuixRadio(selected, onClick, enabled = enabled)
    } else {
        // A selectable row owns the hit target and press feedback. Never retain a departing
        // check mark while another row is selected or let the label shift with selection.
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            if (selected) Icon(Icons.Outlined.Check, null,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = if (enabled) 1f else .38f))
        }
    }
}

@Composable
fun BrowserProgress(modifier: Modifier = Modifier, progress: (() -> Float)? = null) {
    if (LocalMiuix.current) {
        if (progress == null) MiuixProgress(modifier)
        else MiuixProgress(progress, modifier)
    } else {
        if (progress == null) LinearProgressIndicator(modifier)
        else LinearProgressIndicator(progress, modifier)
    }
}

@Composable
fun BrowserSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?) {
    if (LocalMiuix.current) MiuixSwitch(checked, onCheckedChange)
    else Switch(checked, onCheckedChange)
}

@Composable
fun CheckboxSetting(title: String, summary: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    if (LocalMiuix.current) {
        CheckboxPreference(title, checked, change, summary = summary, enabled = enabled,
            insideMargin = PaddingValues(16.dp))
    } else {
        Row(Modifier.fillMaxWidth().toggleable(checked, enabled, Role.Checkbox, onValueChange = change)
            .heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Checkbox(checked, null, enabled = enabled)
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

enum class ActionStyle { Primary, Tonal, Outlined }

@Composable
fun BrowserButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    style: ActionStyle = ActionStyle.Primary, contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    shape: Shape = ButtonDefaults.shape, content: @Composable RowScope.() -> Unit,
) {
    if (!LocalMiuix.current) {
        when (style) {
            ActionStyle.Primary -> Button(onClick, modifier, enabled, shape = shape, contentPadding = contentPadding, content = content)
            ActionStyle.Tonal -> FilledTonalButton(onClick, modifier, enabled, shape = shape, contentPadding = contentPadding, content = content)
            ActionStyle.Outlined -> OutlinedButton(onClick, modifier, enabled, shape = shape, contentPadding = contentPadding, content = content)
        }
        return
    }
    val colors = MaterialTheme.colorScheme
    val primary = style == ActionStyle.Primary
    val fill = if (primary) colors.primary else colors.surfaceContainerHigh
    val ink = if (primary) colors.onPrimary else colors.onSurface
    MiuixButton(onClick, modifier, enabled = enabled,
        minWidth = 0.dp, minHeight = 48.dp, insideMargin = contentPadding,
        colors = MiuixButtons.buttonColors(color = fill, contentColor = ink)) {
        val scope = this
        CompositionLocalProvider(LocalContentColor provides if (enabled) ink else colors.onSurface.copy(alpha = .38f)) {
            ProvideTextStyle(MiuixTheme.textStyles.headline2) { content(scope) }
        }
    }
}

/** Keep lazy list keys, long press and accessibility actions on the row, inside its rounded surface. */
@Composable
fun BrowserListItem(
    headlineContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    supportingContent: (@Composable () -> Unit)? = null, leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null, card: Boolean = false,
    containerColor: Color = MaterialTheme.colorScheme.surface,
) {
    if (!LocalMiuix.current) {
        ListItem(headlineContent, modifier = modifier, supportingContent = supportingContent,
            leadingContent = leadingContent, trailingContent = trailingContent,
            colors = ListItemDefaults.colors(containerColor = containerColor))
        return
    }
    val row: @Composable () -> Unit = {
        BasicComponent(modifier = modifier, startAction = leadingContent,
            endActions = if (trailingContent == null) null else ({ trailingContent() }),
            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
            ProvideTextStyle(MiuixTheme.textStyles.main) { headlineContent() }
            if (supportingContent != null) {
                Spacer(Modifier.height(4.dp))
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
                    ProvideTextStyle(MiuixTheme.textStyles.body2) { supportingContent() }
                }
            }
        }
    }
    if (card) MiuixCard(Modifier.padding(horizontal = preferenceGutter, vertical = 4.dp).fillMaxWidth(),
        cornerRadius = 16.dp, insideMargin = PaddingValues(0.dp),
        colors = MiuixCards.defaultColors(color = containerColor, contentColor = MaterialTheme.colorScheme.onSurface)) {
        row()
    } else row()
}
