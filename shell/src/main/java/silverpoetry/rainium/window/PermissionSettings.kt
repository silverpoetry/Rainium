package silverpoetry.rainium.window

import silverpoetry.rainium.design.BrowserChoiceSheet
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.design.DialogChoice
import silverpoetry.rainium.design.PageFeedback
import silverpoetry.rainium.design.scrollSemantics
import silverpoetry.rainium.design.R as Artwork

@Composable
internal fun SettingsTabs(labels: List<String>, selected: Int, select: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().selectableGroup().background(colors.onSurface.copy(alpha = .065f), CircleShape)
        .padding(4.dp)) {
        labels.forEachIndexed { index, label ->
            val active = selected == index
            Box(Modifier.weight(1f).clip(CircleShape)
                .background(if (active) colors.surfaceContainerLowest else Color.Transparent)
                .selectable(active, role = Role.Tab) { select(index) }.heightIn(min = 42.dp)
                .padding(horizontal = 8.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
                Text(label, style = MaterialTheme.typography.titleSmall,
                    color = if (active) colors.primary else colors.onSurfaceVariant)
            }
        }
    }
}

internal val SiteRule.permissionText get() = when (this) {
    SiteRule.ASK -> "使用时询问"
    SiteRule.BLOCK -> "拒绝"
    SiteRule.ALLOW -> "允许"
    SiteRule.INHERIT -> "跟随默认设置"
}

internal fun siteChoices(feature: SiteFeature, inherited: SiteRule, current: SiteRule, allow: String?) =
    buildList {
        val ask = feature != SiteFeature.SENSORS
        add(SiteRule.INHERIT to when {
            ask && inherited == SiteRule.BLOCK -> "跟随默认（拒绝并提示）"
            inherited == SiteRule.INHERIT -> "跟随默认设置"
            else -> "跟随默认（${inherited.permissionText}）"
        })
        if (ask && (inherited != SiteRule.ASK || current == SiteRule.ASK)) {
            add(SiteRule.ASK to "使用时询问")
        }
        if (allow != null) add(SiteRule.ALLOW to allow)
        add(SiteRule.BLOCK to if (ask) "拒绝，不再提示" else "拒绝")
    }

internal val SiteFeature.symbol get() = when (this) {
    SiteFeature.LOCATION -> Icons.Outlined.LocationOn
    SiteFeature.CAMERA -> Icons.Outlined.PhotoCamera
    SiteFeature.MICROPHONE -> Icons.Outlined.Mic
    SiteFeature.NOTIFICATIONS -> Icons.Outlined.Notifications
    SiteFeature.CLIPBOARD -> Icons.Outlined.ContentPaste
    SiteFeature.SENSORS -> Icons.Outlined.ScreenRotation
    SiteFeature.LOCAL_NETWORK -> Icons.Outlined.Router
    SiteFeature.LOOPBACK_NETWORK -> Icons.Outlined.PhoneAndroid
    else -> Icons.Outlined.Public
}

// All three views (this site, defaults and saved decisions) use the same order.
// New permissions stay visible even when the engine returns an unordered map.
internal val accessPermissions = listOf(SiteFeature.LOCATION, SiteFeature.CAMERA, SiteFeature.MICROPHONE,
    SiteFeature.NOTIFICATIONS, SiteFeature.CLIPBOARD)
internal val devicePermissions = SiteFeature.entries.filter { it.permission && it !in accessPermissions }
internal val pageControls = SiteFeature.entries.filterNot { it.permission }
internal val siteFeatureOrder = accessPermissions + devicePermissions + pageControls

@Composable
internal fun PermissionRow(feature: SiteFeature, status: String, enabled: Boolean = true, choose: () -> Unit) {
    SiteValueRow(feature.symbol, feature.label, status, enabled, choose)
}

/** When text scales up the value wraps under the label, leaving room for the arrow. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SiteValueRow(icon: ImageVector, label: String, status: String, enabled: Boolean = true, choose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth()
        .then(if (enabled) Modifier.clickable(role = Role.Button, onClick = choose) else Modifier)
        .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, Modifier.size(21.dp), tint = colors.onSurface)
        FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, Modifier.padding(end = 8.dp).align(Alignment.CenterVertically),
                style = MaterialTheme.typography.bodyLarge, color = colors.onSurface)
            Text(status, Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant)
        }
        if (enabled) Icon(painterResource(Artwork.drawable.ic_arrow), null, Modifier.size(16.dp),
            tint = colors.onSurfaceVariant.copy(alpha = .65f))
    }
}

@Composable
internal fun PermissionSettings(profile: BrowsingData, modifier: Modifier) {
    val feedback = remember(profile) { PageFeedback() }
    var defaults by remember(profile) { mutableStateOf(profile.permissionDefaults()) }
    var chosen by remember(profile) { mutableStateOf<SiteFeature?>(null) }
    val scroll = rememberLazyListState()
    val colors = MaterialTheme.colorScheme

    @Composable fun preference(feature: SiteFeature) {
        val value = defaults?.get(feature) ?: return
        PermissionRow(feature, if (value.managed) "由管理员设置" else value.rule.permissionText,
            enabled = !value.managed) { chosen = feature }
    }

    feedback.Host(modifier) { layer ->
        LazyColumn(state = scroll, modifier = layer.fillMaxSize().scrollSemantics(scroll),
            contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (defaults == null) item {
                TextButton({ defaults = profile.permissionDefaults() }) { Text("暂时无法读取，重试") }
            } else {
                if (accessPermissions.any { defaults?.containsKey(it) == true }) item {
                    SettingsGroup("网站权限") { accessPermissions.forEach { preference(it) } }
                }
                if (devicePermissions.any { defaults?.containsKey(it) == true }) item {
                    SettingsGroup("设备与网络") { devicePermissions.forEach { preference(it) } }
                }
                item {
                    Text("已单独设置的网站仍按原来的选择处理。", Modifier.padding(horizontal = 12.dp),
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
        }
    }
    chosen?.let { feature ->
        val value = defaults?.get(feature) ?: return@let
        BrowserChoiceSheet(feature.label, { chosen = null }) { finish ->
            feature.defaultChoices.forEach { rule ->
                DialogChoice(rule.permissionText, value.rule == rule,
                    summary = if (rule == SiteRule.BLOCK && feature != SiteFeature.SENSORS)
                        "拒绝时在底部短暂提示" else null) {
                    finish {
                        chosen = null
                        if (rule != value.rule && !profile.changeDefault(feature, rule)) {
                            feedback.show("无法修改，请重试")
                        }
                        defaults = profile.permissionDefaults()
                    }
                }
            }
        }
    }
}
