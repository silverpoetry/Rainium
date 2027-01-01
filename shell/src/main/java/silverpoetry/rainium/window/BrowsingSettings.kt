package silverpoetry.rainium.window

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import silverpoetry.rainium.browser.VideoAction
import silverpoetry.rainium.design.BrowserChoiceSheet
import silverpoetry.rainium.design.DialogChoice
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

internal enum class PlayerPanel { QUICK, SPEED, EDIT, DETAILS }

@Composable
internal fun PlayerSettings(panel: PlayerPanel, options: BrowserPreferences, mode: PictureMode,
    scale: (PictureMode) -> Unit, open: (PlayerPanel?) -> Unit, quick: List<VideoTool>,
    invoke: (VideoTool) -> Unit, rate: Float, speed: (Int) -> Unit) {
    when (panel) {
        PlayerPanel.QUICK, PlayerPanel.SPEED ->
            PlayerQuickControls(panel, options, mode, scale, open, quick, invoke, rate, speed)
        PlayerPanel.DETAILS, PlayerPanel.EDIT -> {
            val motion = rememberPanelMotion(true) { open(null) }
            BackHandler(onBack = motion::close)
            val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
            val corners = rememberWindowCorners()
            val title = if (panel == PlayerPanel.EDIT) "编辑工具栏" else SettingPage.VIDEO.title
            Surface(Modifier.fillMaxSize().graphicsLayer {
                shape = corners
                clip = motion.progress < 1f
                translationX = (1f - motion.progress) * size.width *
                    if (direction == androidx.compose.ui.unit.LayoutDirection.Ltr) 1f else -1f
            }.blockMovingTouches(motion.closing).semantics { paneTitle = title },
                color = MaterialTheme.colorScheme.surfaceContainerLow) {
                if (panel == PlayerPanel.EDIT) VideoEditorPage(options, "返回播放器", motion::close)
                else PlayerPreferencesPage(options, "返回播放器", motion::close)
            }
        }
    }
}

private data object VideoEditorKey : top.yukonga.miuix.kmp.nav.core.NavKey

@Composable
internal fun PlayerPreferencesPage(options: BrowserPreferences, backLabel: String, back: (() -> Unit)?) {
    var editing by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val close = { editing = false }
    BackHandler(enabled = editing && !LocalMiuix.current, onBack = close)
    SettingsStack(if (editing) VideoEditorKey else null, onBack = close, index = {
        SettingsPageFrame(SettingPage.VIDEO.title, backLabel, back,
            scrollState = rememberScrollState(), glassEnabled = options[Option.DOCK_BLUR]) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                PlayerSettingGroups(options) { editing = true }
            }
        }
    }, detail = { VideoEditorPage(options, "返回播放器设置", close) })
}

@Composable
private fun VideoEditorPage(options: BrowserPreferences, backLabel: String, back: () -> Unit) {
    SettingsPageFrame("编辑工具栏", backLabel, back,
        scrollState = rememberScrollState(), glassEnabled = options[Option.DOCK_BLUR]) {
        Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) { VideoToolbarEditor(options) }
    }
}

@Composable
private fun PlayerSettingGroups(options: BrowserPreferences, edit: () -> Unit) {
    var picking by remember { mutableStateOf(false) }
    SettingsGroup("") {
        SettingLink("编辑工具栏", "播放器顶栏、底栏和网页悬浮条", R.drawable.ic_edit, action = edit)
    }
    for ((name, keys) in playerGroups) {
        SettingsGroup(name) {
            SettingsSwitches(SettingPage.VIDEO, options, keys = keys)
            if (Option.AUTO_WIDE in keys) {
                SettingLink("长按倍率", options.holdRate.rateLabel, R.drawable.player_rate) { picking = true }
            }
        }
    }
    if (picking) BrowserChoiceSheet("长按倍率", { picking = false }, "松开恢复原速。当前播放更快时保持原速。") { finish ->
        VideoAction.holdSpeeds.forEach { rate ->
            DialogChoice(rate.rateLabel, rate == options.holdRate) { finish { picking = false; options.chooseRate(rate) } }
        }
    }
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
