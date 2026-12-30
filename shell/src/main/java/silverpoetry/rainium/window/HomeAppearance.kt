package silverpoetry.rainium.window

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import silverpoetry.rainium.design.R as Glyphs
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import silverpoetry.rainium.browser.HomeBlock
import silverpoetry.rainium.browser.ToolbarKind
import silverpoetry.rainium.design.ActionStyle
import silverpoetry.rainium.design.BrowserButton
import silverpoetry.rainium.design.BrowserSwitch
import silverpoetry.rainium.design.LocalMiuix
import silverpoetry.rainium.design.PreferenceSlider
import kotlin.math.roundToInt

@Composable
internal fun EditorHeader(title: String, enabled: Boolean, back: (() -> Unit)?, close: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    @Composable fun control(icon: ImageVector, label: String, action: () -> Unit) {
        IconButton(action, enabled = enabled, modifier = Modifier.size(48.dp)) {
            Box(Modifier.size(32.dp).background(colors.onSurface.copy(alpha = .07f), CircleShape),
                contentAlignment = Alignment.Center) {
                Icon(icon, label, Modifier.size(21.dp))
            }
        }
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically) {
        if (back == null) Spacer(Modifier.size(48.dp)) else control(ImageVector.vectorResource(Glyphs.drawable.ic_back), "返回壁纸", back)
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Text(title, Modifier.semantics { heading() }, fontSize = 19.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        control(Icons.Outlined.KeyboardArrowDown, "收起" + title, close)
    }
}

@Composable
internal fun EditorGroup(content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = if (LocalMiuix.current) RoundedCornerShape(20.dp) else MaterialTheme.shapes.extraLarge
    val fill = colors.surfaceContainerLowest.copy(alpha = if (LocalMiuix.current) .78f else 1f)
    Column(Modifier.fillMaxWidth().clip(shape).background(fill), content = content)
}

@Composable
internal fun EditHomeBlocks(session: HomeEditSession, kind: ToolbarKind) {
    val draft = session.draft
    val enabled = session.canAdjust && session.editing == null
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < .5f
    EditorGroup {
        draft.order.forEachIndexed { index, block ->
            val visible = block !in draft.hidden
            val add = block == HomeBlock.SITES && draft.sites.isEmpty()
            val (icon, tint) = when (block) {
                HomeBlock.CLOCK -> Icons.Outlined.Schedule to if (dark) Color(0xFFABA8FF) else Color(0xFF6258CF)
                HomeBlock.SEARCH -> ImageVector.vectorResource(Glyphs.drawable.ic_search) to colors.primary
                HomeBlock.SITES -> ImageVector.vectorResource(R.drawable.ic_grid) to if (dark) Color(0xFF60DAC5) else Color(0xFF168777)
            }
            val action = if (add) Modifier.clickable(enabled, onClickLabel = "添加网站") { session.editing = -1 }
                else Modifier.toggleable(visible, enabled, role = Role.Switch) {
                    if (it != visible) session.update(draft.toggle(block))
                }
            Row(Modifier.fillMaxWidth().then(action).heightIn(min = 62.dp).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(34.dp).background(tint.copy(alpha = .12f), RoundedCornerShape(11.dp)),
                    contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(21.dp), tint = tint) }
                Text(block.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                if (add) {
                    Text("添加", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(20.dp),
                        tint = colors.onSurfaceVariant)
                } else BrowserSwitch(visible, null)
            }
            if (index < draft.order.lastIndex) HorizontalDivider(Modifier.padding(start = 62.dp, end = 16.dp),
                thickness = .5.dp, color = colors.onSurface.copy(alpha = .08f))
        }
    }
    HomeAdjustment("组件间距", draft.style.spacing, 8..52, enabled) {
        session.update(draft.copy(style = draft.style.copy(spacing = it)))
    }
    if (kind in draft.anchors) {
        BrowserButton(style = ActionStyle.Tonal, onClick = { session.resetPlacement(kind) }, enabled = enabled,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("恢复默认位置") }
    }
}

@Composable
internal fun HomeAdjustment(label: String, value: Int, limits: IntRange, enabled: Boolean, update: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    EditorGroup {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 14.dp, bottom = 10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Box(Modifier.widthIn(min = 42.dp).background(colors.primary.copy(alpha = .10f), CircleShape)
                    .padding(horizontal = 9.dp, vertical = 3.dp), contentAlignment = Alignment.Center) {
                    Text(value.toString(), color = colors.primary, fontWeight = FontWeight.Medium,
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
            PreferenceSlider(value.toFloat(), { next ->
                val rounded = next.roundToInt()
                if (rounded != value) update(rounded)
            }, range = limits.first.toFloat()..limits.last.toFloat(), enabled = enabled,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp).semantics { contentDescription = label })
        }
    }
}
