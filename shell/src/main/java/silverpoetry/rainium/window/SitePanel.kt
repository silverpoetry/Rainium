package silverpoetry.rainium.window

import silverpoetry.rainium.design.browserVerticalScroll
import silverpoetry.rainium.design.BrowserButton
import silverpoetry.rainium.design.BrowserSwitch
import silverpoetry.rainium.design.DialogChoice
import silverpoetry.rainium.design.BrowserDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SitePanel(initial: SiteControls, browser: BrowserWindow, dismiss: () -> Unit) {
    var current by remember(initial) { mutableStateOf(initial) }
    var failed by remember(initial) { mutableStateOf(false) }
    var clearConfirm by remember(initial) { mutableStateOf(false) }
    var clearing by remember(initial) { mutableStateOf(false) }
    var cleared by remember(initial) { mutableStateOf(false) }
    var chosen by remember(current.key) { mutableStateOf<SiteFeature?>(null) }
    var denied by remember(current.key) { mutableStateOf(false) }
    var changedPermissions by remember(current.key) { mutableStateOf(false) }
    val reload = cleared || changedPermissions || listOf(SiteFeature.SCRIPT, SiteFeature.IMAGES, SiteFeature.SENSORS).any {
        current.values[it]?.enabled != initial.values[it]?.enabled
    }
    fun apply(feature: SiteFeature, rule: SiteRule) {
        denied = false
        if (feature.permission && rule == SiteRule.ALLOW) {
            browser.siteAction(current.key, SiteAction.Allow(feature)) { answer ->
                denied = answer == SiteActionResult.DENIED
                failed = !denied && answer != SiteActionResult.FINISHED
                if (answer == SiteActionResult.FINISHED) {
                    changedPermissions = true
                    browser.siteControls(current.key)?.let { current = it }
                }
            }
            return
        }
        val updated = browser.siteControls(initial.key, feature to rule)
        failed = updated == null || updated.values[feature]?.rule != rule
        if (updated != null) current = updated
        if (feature.permission && !failed) changedPermissions = true
    }
    fun stop() {
        browser.siteAction(current.key, SiteAction.StopCapture) {
            failed = it != SiteActionResult.FINISHED
            if (!failed) browser.siteControls(current.key)?.let { latest -> current = latest }
        }
    }

    AdaptivePanel("网站设置", dismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 12.dp)) {
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).browserVerticalScroll(rememberScrollState())) {
                Text(if (initial.key.tab.mode == BrowsingMode.PRIVATE) "无痕网站设置" else "网站设置",
                    style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                val origin = initial.key.origin
                Text(if (origin.startsWith("http://")) origin.removeSuffix(":80") else origin.removeSuffix(":443"),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3, overflow = TextOverflow.MiddleEllipsis)
                val connectionInfo = initial.failure?.description ?: when (initial.connection) {
                    Connection.ENCRYPTED -> "连接已加密，证书有效。"
                    Connection.HTTP -> "使用 HTTP 连接，传输内容未加密。"
                    Connection.WARNING -> "网页中含有不安全的内容。"
                    Connection.DANGEROUS -> "连接不安全，请勿输入密码或付款信息。"
                    Connection.UNKNOWN -> "暂时无法确认连接安全性。"
                }
                Text(connectionInfo, style = MaterialTheme.typography.bodySmall,
                    color = if (initial.connection == Connection.ENCRYPTED) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.error)

                if (current.capturing.isNotEmpty() || current.sharingScreen) {
                    val devices = current.capturing.map { it.label } + listOfNotNull("当前标签页".takeIf { current.sharingScreen })
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("正在使用" + devices.joinToString("、"), Modifier.weight(1f))
                        TextButton(onClick = ::stop) { Text("停止共享") }
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                for ((feature, value) in current.values) {
                    if (feature == current.values.keys.firstOrNull { it.permission }) {
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        Text("网站权限", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    SiteRuleRow(feature, value, { chosen = feature }) { apply(feature, it) }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                if (cleared) {
                    Text("已请求清除此网站的数据。重新加载后检查登录状态。", style = MaterialTheme.typography.bodySmall)
                } else {
                    TextButton(onClick = { clearConfirm = true }, enabled = !clearing) {
                        Text(if (clearing) "正在清除…" else "清除网站数据", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            if (denied) Text("系统未允许此项访问，网站权限未更改。", color = MaterialTheme.colorScheme.error)
            if (failed) Text("网页已变化或操作失败，请重新打开网站设置。", color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(8.dp))
            BrowserButton(onClick = {
                if (reload && browser.siteControls(initial.key) != null) browser.reloadOrStop()
                dismiss()
            }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(if (reload) "重新加载网页" else "完成")
            }
        }
    }
    chosen?.let { feature ->
        val value = current.values[feature] ?: return@let
        val privateMode = current.key.tab.mode == BrowsingMode.PRIVATE
        BrowserDialog(onDismissRequest = { chosen = null },
            title = { Text(feature.label) },
            bodyScrolls = true, text = {
                Column(Modifier.browserVerticalScroll(rememberScrollState())) {
                    Text(current.key.origin, style = MaterialTheme.typography.bodyMedium)
                    Text(if (feature == SiteFeature.CLIPBOARD) "允许后，点按此网站时网页可读取一次剪贴板纯文本。标为敏感的内容不会提供。禁止后仍可手动粘贴。"
                        else if (feature == SiteFeature.SENSORS) "允许后，此网站在前台时可使用设备的运动和方向信息。切换标签或返回桌面时会暂停。"
                        else if (privateMode) "允许后，无痕窗口关闭前此网站可以使用该权限。"
                        else "允许后，此网站下次可以直接使用这项权限。可在这里撤销。",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(12.dp))
                    for ((rule, label) in listOf(SiteRule.INHERIT to "默认", SiteRule.ALLOW to "允许此网站", SiteRule.BLOCK to "禁止")) {
                        DialogChoice(label, value.rule == rule) {
                            chosen = null
                            if (value.rule != rule || !value.systemGranted) apply(feature, rule)
                        }
                    }
                }
            }, confirmButton = { Action(onClick = { chosen = null }) { Text("取消") } })
    }
    if (clearConfirm) {
        BrowserDialog(onDismissRequest = { clearConfirm = false },
            title = { Text("清除网站数据？") },
            text = { Text("将清除 " + initial.key.origin + " 的 Cookie 和本地存储，并停止媒体共享。" +
                "使用同一主机不同端口或共享 Cookie 的网站也可能退出登录。书签和保存的密码会保留。") },
            confirmButton = {
                Action(onClick = {
                    clearConfirm = false
                    clearing = true
                    browser.siteAction(initial.key, SiteAction.ClearData) {
                        clearing = false
                        cleared = it == SiteActionResult.SUBMITTED
                        failed = !cleared
                    }
                }, destructive = true) { Text("清除") }
            },
            dismissButton = { Action(onClick = { clearConfirm = false }) { Text("取消") } })
    }
}

internal val SiteFeature.label get() = when (this) {
    SiteFeature.SCRIPT -> "JavaScript"
    SiteFeature.SOUND -> "声音"
    SiteFeature.AUTO_DARK -> "自动深色网页"
    SiteFeature.IMAGES -> "图片"
    SiteFeature.POPUPS -> "弹出式窗口"
    SiteFeature.SENSORS -> "运动与方向"
    SiteFeature.LOCATION -> "大致位置"
    SiteFeature.CAMERA -> "摄像头"
    SiteFeature.MICROPHONE -> "麦克风"
    SiteFeature.CLIPBOARD -> "读取剪贴板"
    SiteFeature.NOTIFICATIONS -> "网站通知"
}

@Composable
private fun SiteRuleRow(feature: SiteFeature, value: SiteValue, choose: () -> Unit, change: (SiteRule) -> Unit) {
    val policy = when {
        feature == SiteFeature.AUTO_DARK -> when {
            value.rule == SiteRule.INHERIT && value.enabled -> "跟随设置 · 浅色网页转深色"
            value.rule == SiteRule.INHERIT -> "跟随设置 · 仅用网站配色"
            value.enabled -> "系统开启深色模式时转为深色"
            else -> "仅用网站配色"
        }
        value.asks -> "默认"
        value.rule == SiteRule.INHERIT -> if (value.enabled) "默认允许" else "默认禁止"
        value.rule == SiteRule.BLOCK -> "已禁止"
        !value.systemGranted -> "网站已允许，系统未授权"
        else -> "已允许"
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
        .then(if (feature.permission) Modifier.clickable(onClickLabel = "更改" + feature.label, onClick = choose)
            else Modifier.toggleable(value.enabled, role = Role.Switch) { change(if (it) SiteRule.ALLOW else SiteRule.BLOCK) }),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(feature.label)
            Text(policy, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (feature.permission) {
            Text("更改", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 12.dp))
        } else {
            if (value.rule != SiteRule.INHERIT) {
                TextButton(onClick = { change(SiteRule.INHERIT) }) { Text("恢复默认") }
            }
            BrowserSwitch(value.enabled, onCheckedChange = null)
        }
    }
}
