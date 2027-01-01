package silverpoetry.rainium.window

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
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
    val top = window.tablet
    val immersive = options[Option.WEB_TOP_UNDERLAY]
    val canImmerse = !top || window.floatingTop
    SettingsGroup("地址栏位置") {
        Row(Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            for (above in listOf(false, true)) {
                LayoutChoice(above, top == above, immersive && (!above || options[Option.MIUIX]),
                    window.expanded, !writing) {
                    if (above != top) options.set(window.switch, window.overrideForTablet(above))
                }
            }
        }
        SettingsToggle("网页顶栏沉浸", when {
            !canImmerse -> "切换到底栏或 MIUIX 风格后可用"
            top -> "网页延伸到状态栏和悬浮顶栏下方"
            else -> "网页延伸到状态栏下方"
        }, immersive, canImmerse && !writing) { options.set(Option.WEB_TOP_UNDERLAY, it) }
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
            SettingLink("编辑工具栏", "排列按钮和扩展，设置长按与上滑操作",
                R.drawable.ic_toolbar, enabled = !writing) { edit(bar, ToolbarSection.BUTTONS) }
            SettingLink("编辑菜单", "选择功能和扩展，调整顺序", R.drawable.ic_grid, enabled = !writing) {
                edit(bar, ToolbarSection.MENU)
            }
            SettingsToggle("上滑快捷方式", "上滑工具栏按钮执行快捷操作", options[Option.SWIPE_UP], !writing) {
                options.set(Option.SWIPE_UP, it)
            }
        }
    }
    SettingsGroup("界面与材质") {
        SettingPair("界面风格", "Material", "MIUIX", options[Option.MIUIX]) { options.set(Option.MIUIX, it) }
        if (window.floating || window.floatingTop) {
            SettingsToggle("背景模糊",
                "用于工具栏、搜索建议和菜单", options[Option.DOCK_BLUR], !writing) {
                options.set(Option.DOCK_BLUR, it)
            }
            val glassReady = silverpoetry.rainium.design.supportsGlass()
            SettingsToggle("液态玻璃", when {
                !glassReady -> "当前设备不支持折射效果"
                !options[Option.DOCK_BLUR] -> "请先开启背景模糊"
                else -> "为悬浮控件增加折射和高光"
            }, options[Option.LIQUID_BAR], glassReady && options[Option.DOCK_BLUR] && !writing) {
                options.set(Option.LIQUID_BAR, it)
            }
            if (glassReady && options[Option.DOCK_BLUR] && options[Option.LIQUID_BAR]) {
                SettingPair("玻璃模糊程度", "轻柔", "较强", options[Option.STRONG_GLASS_BLUR]) {
                    options.set(Option.STRONG_GLASS_BLUR, it)
                }
            }
        }
    }
    SettingsGroup("标签页") {
        SettingPair("标签页视图", "卡片", "列表", options[Option.TAB_LIST]) { options.set(Option.TAB_LIST, it) }
        SettingsToggle("从底部排列标签页", "第一行靠近屏幕底部，后面的标签页往上排", options[Option.TABS_FROM_BOTTOM]) {
            options.set(Option.TABS_FROM_BOTTOM, it)
        }
    }
    SettingsGroup("主页") {
        SettingsToggle("主页编辑按钮", "也可长按主页空白处编辑", options[Option.HOME_EDIT]) {
            options.set(Option.HOME_EDIT, it)
        }
        if (options[Option.HOME_EDIT]) SettingPair("编辑按钮位置", "左侧", "右侧", !options[Option.HOME_EDIT_LEFT]) {
            options.set(Option.HOME_EDIT_LEFT, !it)
        }
    }
}

/** The two previews are the actual radio controls. No thumbnails or live browser layers. */
@Composable
private fun RowScope.LayoutChoice(top: Boolean, selected: Boolean, immersive: Boolean, wide: Boolean,
    enabled: Boolean, choose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    val ink = if (selected) colors.primary else colors.onSurfaceVariant
    Column(Modifier.weight(1f).clip(shape).background(colors.onSurface.copy(if (selected) 0f else .045f))
        .then(if (selected) Modifier.background(ink.copy(.075f)).border(1.5.dp, ink, shape) else Modifier)
        .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = choose)
        .padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(if (wide) 102.dp else 58.dp, if (wide) 68.dp else 84.dp)
            .clip(RoundedCornerShape(10.dp)).background(colors.surface)
            .border(1.dp, ink.copy(.34f), RoundedCornerShape(10.dp))) {
            Column(Modifier.fillMaxSize().padding(top = if (immersive) 0.dp else 8.dp)) {
                Spacer(Modifier.fillMaxWidth().height(if (top) 32.dp else 26.dp).background(ink.copy(.16f)))
                for (width in listOf(.92f, .84f, .65f)) {
                    Spacer(Modifier.padding(start = 6.dp, top = 5.dp).fillMaxWidth(width).height(3.dp)
                        .background(colors.onSurface.copy(.14f), CircleShape))
                }
            }
            Row(Modifier.align(if (top) Alignment.TopCenter else Alignment.BottomCenter)
                .padding(horizontal = 5.dp, vertical = 6.dp).fillMaxWidth().height(10.dp)
                .background(ink, CircleShape).padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                val glyph = if (selected) colors.onPrimary else colors.surface
                Spacer(Modifier.size(3.dp).background(glyph, CircleShape))
                Spacer(Modifier.weight(1f).height(4.dp).background(glyph.copy(.72f), CircleShape))
                Spacer(Modifier.size(3.dp).background(glyph, CircleShape))
            }
        }
        Text(if (top) "顶部" else "底部", color = ink, style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal)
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
