package silverpoetry.rainium.window

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.*

@Composable
internal fun EditorHeader(
    title: String, back: () -> Unit, canUndo: Boolean, undo: () -> Unit, canReset: Boolean, reset: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).heightIn(min = TabletStripHeight),
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "返回") }
        Text(title, Modifier.padding(start = 4.dp).weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        IconButton(undo, enabled = canUndo) { Icon(Icons.AutoMirrored.Outlined.Undo, "撤销") }
        IconButton(reset, enabled = canReset) { Icon(Icons.Outlined.RestartAlt, "恢复默认") }
    }
}

/** Selection replaces the preview selector in place. The remove action
 * never covers an icon or steals a drag from the next row. */
@Composable
internal fun MenuEditorHeader(
    home: Boolean, selected: String?, busy: Boolean, removable: Boolean,
    clear: () -> Unit, remove: () -> Unit, choose: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val scale = LocalDensity.current.fontScale
    Row(Modifier.widthIn(max = 584.dp).fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (selected == null) {
            if (scale < 1.4f) Text("预览", Modifier.padding(start = 6.dp).weight(1f),
                style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
            val group = if (scale < 1.4f) Modifier.widthIn(max = 202.dp) else Modifier
            Surface(group.fillMaxWidth(), shape = CircleShape, color = colors.surfaceContainerHigh) {
                Row(Modifier.padding(3.dp)) {
                    for ((flag, label) in listOf(true to "主页", false to "网页")) {
                        val active = flag == home
                        Surface({ choose(flag) }, Modifier.weight(1f).heightIn(min = 48.dp)
                            .semantics { this.selected = active }, enabled = !busy, shape = CircleShape,
                            color = if (active) colors.surface else androidx.compose.ui.graphics.Color.Transparent) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(label, color = if (active) colors.primary else colors.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelLarge, maxLines = 1)
                            }
                        }
                    }
                }
            }
        } else {
            TextButton(clear, enabled = !busy, modifier = Modifier.semantics { contentDescription = "取消选择" }) { Text("取消") }
            Text(selected, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium)
            if (removable) RemoveAction(selected, busy, remove)
        }
    }
}

@Composable
internal fun BarEditorActions(
    selected: BrowserCommand?, empty: Boolean, incoming: BrowserCommand?, hold: BrowserCommand?,
    busy: Boolean, bringIn: (() -> Unit)?, bind: () -> Unit, remove: () -> Unit, clear: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val scaled = LocalDensity.current.fontScale >= 1.4f
    Row(Modifier.widthIn(max = 680.dp).fillMaxWidth().heightIn(min = 56.dp)
        .padding(start = 22.dp, end = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically) {
        when {
            incoming != null -> {
                Text("把“" + incoming.menuLabel + "”放在哪？", Modifier.weight(1f),
                    color = colors.onSurface, style = MaterialTheme.typography.bodyMedium)
                TextButton(clear, enabled = !busy) { Text("取消") }
            }
            selected != null -> {
                Text(selected.menuLabel, Modifier.weight(1f), color = colors.primary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                if (bringIn != null) TextButton(bringIn, enabled = !busy,
                    contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text(if (scaled) "移入" else "移到栏内", maxLines = 1)
                }
                TextButton(bind, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)
                    .semantics { contentDescription = "长按" + selected.label },
                    contentPadding = PaddingValues(horizontal = 10.dp)) {
                    Text(when {
                        scaled -> "长按"
                        bringIn != null -> "长按操作"
                        hold == null -> "设置长按"
                        else -> "长按 · " + hold.menuLabel
                    }, maxLines = 1)
                }
                if (selected !in Toolbar.anchors) RemoveAction(selected.label, busy, remove)
            }
            else -> Text(if (empty) "选择功能填入空位" else "点按编辑，拖动排序",
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun RemoveAction(label: String, busy: Boolean, remove: () -> Unit) {
    TextButton(remove, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)
        .semantics { contentDescription = "移除" + label },
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
        Text("移除", maxLines = 1)
    }
}

@Composable
internal fun HiddenCommands(rail: ToolbarFit, picked: Int, busy: Boolean, pick: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    SettingsGroup("窗口较窄时收起") {
        for ((i, cell) in rail.hidden.withIndex()) {
            val label = cell.command?.menuLabel ?: "空位"
            val index = rail.cells.size + i
            val active = picked == index
            Surface({ pick(index) }, Modifier.fillMaxWidth().padding(horizontal = 5.dp).heightIn(min = 54.dp)
                .semantics { contentDescription = "已收起，" + label; selected = active },
                enabled = !busy,
                shape = RoundedCornerShape(18.dp),
                color = if (active) colors.primary.copy(alpha = .10f) else androidx.compose.ui.graphics.Color.Transparent,
                contentColor = if (active) colors.primary else colors.onSurface) {
                Row(Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (cell.command == null) Icon(Icons.Outlined.Add, null)
                    else ToolbarGlyph(requireNotNull(cell.command))
                    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    if (active) Icon(Icons.Outlined.Check, null, tint = colors.primary)
                }
            }
        }
    }
}

@Composable
internal fun FixedExtensions(draft: Toolbar, rail: ToolbarFit, busy: Boolean, manage: () -> Unit) {
    val label = when {
        rail.pinned.size < draft.extensions.size -> "部分扩展在当前窗口不可用"
        rail.pinned.isEmpty() -> "选择要放在地址栏旁的扩展"
        else -> rail.pinned.joinToString("、") { it.label }
    }
    SettingsGroup("地址栏") { SettingLink("固定扩展", label, R.drawable.ic_tune, enabled = !busy, action = manage) }
}
