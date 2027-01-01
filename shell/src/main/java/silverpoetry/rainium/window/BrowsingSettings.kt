package silverpoetry.rainium.window

import silverpoetry.rainium.design.BrowserSheet
import silverpoetry.rainium.design.BrowserSegments
import silverpoetry.rainium.design.DialogGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.design.LocalMiuix
import silverpoetry.rainium.design.MiuixPreferenceGroup
import silverpoetry.rainium.design.MiuixToggle

internal enum class PlayerPanel { QUICK, DETAILS }

@Composable
internal fun PlayerSettings(panel: PlayerPanel?, options: BrowserPreferences, mode: PictureMode,
    scale: (PictureMode) -> Unit, open: (PlayerPanel?) -> Unit, lock: () -> Unit, pip: (() -> Unit)?) {
    when (panel) {
        null -> return
        PlayerPanel.QUICK -> BrowserSheet("播放选项", { open(null) }, inset = 0.dp) { finish ->
            Text("画面比例", Modifier.padding(start = 16.dp, top = 6.dp, bottom = 10.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
            BrowserSegments(PictureMode.entries.map { it.title }, mode.ordinal,
                { index -> finish { scale(PictureMode.entries[index]); open(null) } }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(16.dp))
            DialogGroup {
                SettingLink("锁定画面", "", R.drawable.player_lock, arrow = false) {
                    finish { open(null); lock() }
                }
                if (pip != null) SettingLink("系统画中画", "", R.drawable.ic_pip, arrow = false) {
                    finish { open(null); pip() }
                }
            }
            Spacer(Modifier.height(12.dp))
            DialogGroup {
                SettingLink("全部播放设置", "网页视频工具、播放行为和手势", R.drawable.ic_tune) {
                    finish { open(PlayerPanel.DETAILS) }
                }
            }
        }
        PlayerPanel.DETAILS -> {
            val motion = rememberPanelMotion(true) { open(null) }
            BackHandler(onBack = motion::close)
            val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
            val corners = rememberWindowCorners()
            val title = SettingPage.VIDEO.title
            Surface(Modifier.fillMaxSize().graphicsLayer {
                shape = corners
                clip = motion.progress < 1f
                translationX = (1f - motion.progress) * size.width *
                    if (direction == androidx.compose.ui.unit.LayoutDirection.Ltr) 1f else -1f
            }.blockMovingTouches(motion.closing).semantics { paneTitle = title },
                color = MaterialTheme.colorScheme.surfaceContainerLow) {
                SettingsPageFrame(title, "返回播放器", motion::close,
                    scrollState = rememberScrollState(), glassEnabled = options[Option.DOCK_BLUR]) {
                    Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        PlayerSettingGroups(options)
                    }
                }
            }
        }
    }
}

@Composable
internal fun PlayerSettingGroups(options: BrowserPreferences) {
    for ((name, keys) in playerGroups) {
        SettingsGroup(name) { SettingsSwitches(SettingPage.VIDEO, options, keys = keys) }
    }
    Text("无痕标签不会在系统媒体卡片中显示。",
        Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun SettingsGroup(name: String, content: @Composable ColumnScope.() -> Unit) {
    if (LocalMiuix.current) {
        MiuixPreferenceGroup(name, content = content)
        return
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (name.isNotEmpty()) Text(name, Modifier.padding(start = 16.dp).semantics { heading() },
            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(vertical = 4.dp), content = content)
    }
}

@Composable
internal fun SettingsSwitches(page: SettingPage, options: BrowserPreferences, keys: Set<Option>? = null) {
    for ((key, title, description) in settingsByPage[page].orEmpty()) {
        if (keys != null && key !in keys) continue
        if (key in videoEntryOptions && key != Option.VIDEO_ASSIST && !options[Option.VIDEO_ASSIST]) continue
        if (key == Option.SAVE_SEARCH_HISTORY && !options[Option.SAVE_HISTORY]) {
            SettingsToggle(title, "开启浏览历史后才能保存搜索记录", false, enabled = false) {}
            continue
        }
        if (key == Option.ARTWORK && !options[Option.DETAILS]) continue
        SettingsToggle(title, description, options[key]) { options.set(key, it) }
    }
}

@Composable
internal fun SettingsToggle(title: String, description: String?, checked: Boolean, enabled: Boolean = true,
    icon: Int? = null, change: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    if (LocalMiuix.current) {
        MiuixToggle(title, description, checked, enabled, change)
        return
    }
    Row(Modifier.fillMaxWidth().toggleable(checked, enabled, Role.Switch, onValueChange = change)
        .heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(painterResource(icon), null, Modifier.padding(horizontal = 6.dp).size(24.dp), tint = colors.onSurfaceVariant)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = colors.onSurface.copy(alpha = if (enabled) 1f else .38f),
                style = MaterialTheme.typography.bodyLarge)
            if (description != null) Text(description, color = colors.onSurfaceVariant.copy(alpha = if (enabled) 1f else .38f),
                style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked, onCheckedChange = null, enabled = enabled)
    }
}
