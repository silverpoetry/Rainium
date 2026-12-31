package silverpoetry.rainium.window

import silverpoetry.rainium.design.browserVerticalScroll
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.design.LocalMiuix
import silverpoetry.rainium.design.MiuixPreferenceGroup
import silverpoetry.rainium.design.MiuixToggle

@Composable
internal fun PlayerSettings(options: BrowserPreferences, close: () -> Unit, safe: PaddingValues, document: Boolean = false) {
    val motion = rememberPanelMotion(true, close)
    BackHandler(onBack = motion::close)
    val title = "播放设置"
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
        val miuix = LocalMiuix.current
        val layoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
        val corners = rememberWindowCorners()
        Surface(Modifier.fillMaxSize().then(if (miuix) Modifier else Modifier.graphicsLayer {
            alpha = .38f * motion.progress
        }).clickable(onClick = motion::close, indication = null, interactionSource = null),
            color = if (miuix) Color.Transparent else colors.scrim) {}
        Surface(Modifier.widthIn(max = 480.dp).fillMaxSize().graphicsLayer {
            shape = corners
            clip = motion.progress < 1f
            translationX = (1f - motion.progress) * size.width *
                if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr) 1f else -1f
        }.blockMovingTouches(motion.closing).semantics { paneTitle = title },
            shadowElevation = if (miuix) 12.dp else 0.dp, color = colors.surfaceContainerLow) {
            Column(Modifier.padding(safe)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).heightIn(min = 60.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = motion::close) {
                        Icon(painterResource(silverpoetry.rainium.design.R.drawable.ic_back), "返回")
                    }
                    Text(title, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleLarge)
                }
                Column(Modifier.fillMaxWidth().browserVerticalScroll(rememberScrollState()).padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    PlayerSettingGroups(options, fromPlayer = true, document = document)
                }
            }
        }
    }
}

@Composable
internal fun PlayerSettingGroups(options: BrowserPreferences, fromPlayer: Boolean = false, document: Boolean = false) {
    for ((name, keys) in playerGroups) {
        if (fromPlayer && keys == videoEntryOptions && !options[Option.VIDEO_ASSIST]) continue
        SettingsGroup(name) {
            SettingsSwitches(SettingPage.VIDEO, options, fromPlayer, document, keys)
        }
    }
    if (!fromPlayer) Text("无痕标签不会在系统媒体卡片中显示。",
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
internal fun SettingsSwitches(page: SettingPage, options: BrowserPreferences, fromPlayer: Boolean = false,
    document: Boolean = false, keys: Set<Option>? = null) {
    for ((key, title, description) in settingsByPage[page].orEmpty()) {
        if (keys != null && key !in keys) continue
        if (fromPlayer && key == Option.VIDEO_ASSIST) continue
        if (key in videoEntryOptions && key != Option.VIDEO_ASSIST && !options[Option.VIDEO_ASSIST]) continue
        if (key == Option.SAVE_SEARCH_HISTORY && !options[Option.SAVE_HISTORY]) {
            SettingsToggle(title, "开启浏览历史后才能保存搜索记录", false, enabled = false) {}
            continue
        }
        if (key == Option.ARTWORK && !options[Option.DETAILS]) continue
        if (document && (key == Option.BACKGROUND || key == Option.ARTWORK || key == Option.SCREEN_ON)) continue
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
