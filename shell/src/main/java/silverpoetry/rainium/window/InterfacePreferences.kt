package silverpoetry.rainium.window

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.Toolbar
import silverpoetry.rainium.browser.WindowLayout
import silverpoetry.rainium.design.LocalMiuix

/** The active bar is supplied by the actual window, never inferred from the
 * right-hand pane of a tablet or the width of an individual settings row. */
@Composable
internal fun InterfacePreferences(
    window: WindowLayout, options: BrowserPreferences, bar: Toolbar?, writing: Boolean,
    save: (Toolbar) -> Unit, edit: (Toolbar, ToolbarSection) -> Unit,
) {
    SettingsGroup("外观") {
        SettingPair("界面风格", "Material", "MIUIX", options[Option.MIUIX]) { options.set(Option.MIUIX, it) }
        SettingPair("标签页视图", "卡片", "列表", options[Option.TAB_LIST]) { options.set(Option.TAB_LIST, it) }
    }
    val top = window.tablet
    SettingsGroup("布局") {
        SettingsToggle("平板模式",
            if (window.expanded) "宽窗口在顶部显示标签页和地址栏" else "窄窗口在顶部显示标签页和地址栏",
            top, !writing) { options.set(window.switch, window.overrideForTablet(it)) }
        if (window.floating || window.floatingTop) {
            SettingsToggle(if (top) "背景模糊" else "底栏背景模糊",
                if (top) "主页工具栏、搜索建议和菜单" else null, options[Option.DOCK_BLUR], !writing) {
                options.set(Option.DOCK_BLUR, it)
            }
        }
        if (bar != null) {
            val label = when {
                top -> "自动隐藏顶栏"
                window.floating -> "滚动时收起底栏"
                else -> "自动隐藏底栏"
            }
            val hint = when {
                top -> "滚动时收起到居中网址，轻点展开顶栏"
                window.floating -> "收起到网址，轻点展开"
                else -> "向上滑动收起，向下滑动显示"
            }
            SettingsToggle(label, hint, bar.autoHide, !writing) { save(bar.copy(autoHide = it)) }
        }
    }
    SettingsGroup("工具栏与菜单") {
        if (bar == null) {
            Text("无法读取布局，原有设置已保留", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
        } else {
            val name = when {
                top -> "编辑平板顶栏"
                window.floating -> "编辑悬浮底栏"
                else -> "编辑手机底栏"
            }
            SettingLink(name, if (window.floating) "左右滑动网址切换标签，下拉让出页底" else "按钮顺序、长按操作和固定扩展",
                R.drawable.ic_toolbar, enabled = !writing) { edit(bar, ToolbarSection.BUTTONS) }
            SettingLink("编辑菜单", "排列常用功能和扩展", R.drawable.ic_grid, enabled = !writing) {
                edit(bar, ToolbarSection.MENU)
            }
        }
    }
}

/** Two mutually exclusive choices. Never require reversing a negative switch
 * to discover a different layout. Let the labels wrap below the title if needed. */
@Composable
internal fun SettingPair(
    title: String, first: String, second: String, secondSelected: Boolean, change: (Boolean) -> Unit,
) {
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val color = MaterialTheme.colorScheme
    if (LocalMiuix.current) {
        silverpoetry.rainium.design.MiuixChoice(title, listOf(first, second),
            if (secondSelected) 1 else 0) { change(it == 1) }
        return
    }
    val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
    val thumb by animateFloatAsState(if (secondSelected) 1f else 0f, spring(.94f, 530f), label = "Choice position")
    val narrowWidth = 188.dp * fontScale.coerceAtMost(1.48f)
    val caption = @Composable {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = color.onSurface)
    }
    val picker = @Composable { modifier: Modifier ->
        Box(modifier.selectableGroup().clip(CircleShape).background(color.surfaceContainer)
            .padding(3.dp)) {
            Box(Modifier.matchParentSize().graphicsLayer {
                translationX = size.width * .5f * thumb * if (direction == androidx.compose.ui.unit.LayoutDirection.Ltr) 1 else -1
            }) {
                Spacer(Modifier.fillMaxHeight().fillMaxWidth(.5f)
                    .background(color.secondaryContainer, CircleShape))
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                listOf(first, second).forEachIndexed { index, text ->
                    val active = secondSelected == (index == 1)
                    Box(Modifier.weight(1f).heightIn(min = 48.dp)
                        .clip(CircleShape).selectable(active, role = Role.RadioButton) { change(index == 1) }
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center) {
                        Text(text, style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            color = when {
                                !active -> color.onSurfaceVariant
                                else -> color.onSecondaryContainer
                            })
                    }
                }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 17.dp, vertical = 5.dp)) {
        if (maxWidth < narrowWidth + 82.dp * fontScale) {
            Column(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                caption()
                picker(Modifier.fillMaxWidth())
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                caption()
                picker(Modifier.width(narrowWidth))
            }
        }
    }
}
