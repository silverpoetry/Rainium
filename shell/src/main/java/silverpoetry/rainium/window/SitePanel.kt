package silverpoetry.rainium.window

import silverpoetry.rainium.design.BrowserSheet
import androidx.compose.ui.res.vectorResource
import silverpoetry.rainium.design.BrowserChoiceSheet
import android.Manifest.permission
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import silverpoetry.rainium.design.BrowserSwitch
import silverpoetry.rainium.design.DialogChoice
import silverpoetry.rainium.design.DialogGroup
import silverpoetry.rainium.design.SheetSectionLabel
import silverpoetry.rainium.design.BrowserDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Refresh
import silverpoetry.rainium.design.DialogLink
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SitePanel(initial: SiteControls, browser: BrowserWindow, dismiss: () -> Unit, focus: SiteFeature? = null,
    address: String, commands: CommandContext, run: (BrowserCommand) -> Boolean) {
    var details by remember(initial, address) { mutableStateOf(false) }
    val privateMode = initial.key.tab.mode == BrowsingMode.PRIVATE
    var current by remember(initial) { mutableStateOf(initial) }
    var failed by remember(initial) { mutableStateOf(false) }
    var clearConfirm by remember(initial) { mutableStateOf(false) }
    var clearing by remember(initial) { mutableStateOf(false) }
    var cleared by remember(initial) { mutableStateOf(false) }
    var chosen by remember(current.key, focus) { mutableStateOf(focus) }
    val context = LocalContext.current
    var pending by remember(current.key) { mutableStateOf<SiteFeature?>(null) }
    var systemDenied by remember(current.key) { mutableStateOf<SiteFeature?>(null) }
    var denied by remember(current.key) { mutableStateOf<SiteFeature?>(null) }
    val reload = cleared || current.values.any { (feature, value) ->
        val original = initial.values[feature]
        when {
            feature.permission -> value != original
            feature == SiteFeature.SCRIPT || feature == SiteFeature.IMAGES -> value.enabled != original?.enabled
            else -> false
        }
    }
    fun apply(feature: SiteFeature, rule: SiteRule) {
        if (denied == feature) denied = null
        if (systemDenied == feature) systemDenied = null
        if (feature.permission && rule == SiteRule.ALLOW) {
            browser.siteAction(current.key, SiteAction.Allow(feature)) { answer ->
                denied = feature.takeIf { answer == SiteActionResult.DENIED }
                failed = denied == null && answer != SiteActionResult.FINISHED
                if (answer == SiteActionResult.FINISHED) {
                    browser.siteControls(current.key)?.let { current = it }
                }
            }
            return
        }
        val updated = browser.siteControls(initial.key, feature to rule)
        val result = updated?.values?.get(feature)
        failed = result == null || when {
            feature.permission || rule == SiteRule.INHERIT -> result.rule != rule
            else -> result.enabled != (rule == SiteRule.ALLOW)
        }
        if (updated != null) current = updated
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val feature = pending ?: return@rememberLauncherForActivityResult
        pending = null
        // Re-read both the origin and the OS grant after the activity resumes.
        val latest = browser.siteControls(initial.key)
        when {
            latest == null -> failed = true
            latest.values[feature]?.systemGranted == true -> apply(feature, SiteRule.ALLOW)
            else -> {
                current = latest
                systemDenied = feature
            }
        }
    }
    fun chooseRule(feature: SiteFeature, rule: SiteRule) {
        if (pending != null) return
        val permissions = when (feature) {
            SiteFeature.CAMERA -> arrayOf(permission.CAMERA)
            SiteFeature.MICROPHONE -> arrayOf(permission.RECORD_AUDIO)
            SiteFeature.LOCATION -> arrayOf(permission.ACCESS_COARSE_LOCATION)
            SiteFeature.NOTIFICATIONS -> if (android.os.Build.VERSION.SDK_INT >= 33)
                arrayOf(permission.POST_NOTIFICATIONS) else emptyArray()
            else -> emptyArray()
        }
        if (rule == SiteRule.ALLOW && current.connection == Connection.ENCRYPTED &&
            current.values[feature]?.systemGranted == false && permissions.isNotEmpty()) {
            pending = feature
            request.launch(permissions)
        } else apply(feature, rule)
    }
    val systemSettings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val latest = browser.siteControls(initial.key)
        if (latest == null) failed = true else {
            current = latest
            if (latest.values[systemDenied]?.systemGranted == true) systemDenied = null
        }
    }

    fun closeChoice() {
        chosen = null
        if (focus != null) dismiss()
    }
    // A denial opens the relevant decision directly, without stacking two panels.
    if (focus != null && chosen == null && pending == null && !failed && denied == null && systemDenied == null) {
        LaunchedEffect(Unit) { dismiss() }
        return
    }
    // Keep the parent position while a child owns the sheet. Two visible handles would
    // also let the underlying website settings receive a second drag or back event.
    val settingsScroll = rememberScrollState()
    val title = if (privateMode) "无痕网站设置" else "网站设置"
    val origin = initial.key.origin
    val connectionInfo = initial.failure?.description ?: when (initial.connection) {
        Connection.ENCRYPTED -> "连接已加密，证书有效。"
        Connection.HTTP -> "使用 HTTP 连接，传输内容未加密。"
        Connection.WARNING -> "网页中含有不安全的内容。"
        Connection.DANGEROUS -> "连接不安全，请勿输入密码或付款信息。"
        Connection.UNKNOWN -> "暂时无法确认连接安全性。"
    }
    if (details) {
        WebsiteDetails(address, initial, connectionInfo, browser) { details = false }
        return
    }
    val showSettings = focus == null || failed || denied != null || systemDenied != null
    if (showSettings && chosen == null) BrowserSheet(title, dismiss, inset = 0.dp,
        scrollState = settingsScroll) { finish ->
        DialogGroup {
            Row(Modifier.fillMaxWidth().clickable(onClickLabel = "查看网址和证书") { finish { details = true } }
                .padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(if (origin.startsWith("http://")) origin.removeSuffix(":80") else origin.removeSuffix(":443"),
                        style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
                    Text(connectionInfo, style = MaterialTheme.typography.bodySmall,
                        color = if (initial.connection == Connection.ENCRYPTED) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.error)
                }
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val add = listOf(BrowserCommand.SAVE_BOOKMARK, BrowserCommand.PIN_HOME, BrowserCommand.PIN_DESKTOP)
                .filter { commands.enabled(it) }
            if (add.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp).padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (tool in add) CommandTile(tool, if (tool == BrowserCommand.SAVE_BOOKMARK) "添加书签" else tool.menuLabel,
                    enabled = true, highlighted = true,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                        .clickable(role = Role.Button) { finish { if (!run(tool)) dismiss() } })
            }
        }
        val percent = remember(initial.key) { browser.pageZoom() }
        if (percent != null && commands.enabled(BrowserCommand.TEXT_SIZE)) {
            NextSiteGroup {
                SiteValueRow(ImageVector.vectorResource(R.drawable.ic_page), "网页缩放", "$percent%") {
                    finish { if (!run(BrowserCommand.TEXT_SIZE)) dismiss() }
                }
            }
        }
        val colors = MaterialTheme.colorScheme
        val type = MaterialTheme.typography
        @Composable fun permissions(label: String, features: List<SiteFeature>) {
            if (features.none { it in current.values }) return
            SheetSectionLabel(label)
            DialogGroup {
                for (feature in features) {
                    val value = current.values[feature] ?: continue
                    val blocked = privateMode && feature == SiteFeature.NOTIFICATIONS
                    PermissionRow(feature, value.status(blocked)) {
                        finish { chosen = feature }
                    }
                    if (systemDenied == feature) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                            Text("系统未授予此权限，网站设置未更改。", color = colors.onSurfaceVariant,
                                style = type.bodyMedium)
                            TextButton(onClick = {
                                runCatching { systemSettings.launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null))) }.onFailure { failed = true }
                            }) { Text("打开系统设置") }
                        }
                    } else if (denied == feature) {
                        Text(if (current.connection == Connection.ENCRYPTED) "无法允许此项访问，请检查系统权限。"
                            else "请通过 HTTPS 访问后再授权。", Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp),
                            color = colors.error, style = type.bodyMedium)
                    }
                }
            }
        }
        permissions("网站权限", accessPermissions)
        permissions("设备与网络", devicePermissions)
        if (pageControls.any { it in current.values }) {
            SheetSectionLabel("网页内容")
            DialogGroup {
                for (feature in pageControls) {
                    val value = current.values[feature] ?: continue
                    PageControl(feature, value) { apply(feature, it) }
                }
            }
        }
        if (reload) {
            NextSiteGroup {
                DialogLink("重新加载网页", Icons.Outlined.Refresh, summary = "让更改在当前页面生效") {
                    finish {
                        dismiss()
                        if (browser.siteControls(initial.key) != null) browser.reloadOrStop()
                    }
                }
            }
        }
        if (!privateMode) {
            SheetSectionLabel("网站数据")
            if (cleared) {
                Text("已请求清除此网站的数据。重新加载后检查登录状态。", Modifier.padding(horizontal = 16.dp),
                    style = type.bodyMedium, color = colors.onSurfaceVariant)
            } else DialogGroup {
                Column(Modifier.fillMaxWidth().clickable(enabled = !clearing, role = Role.Button) { clearConfirm = true }
                    .padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(if (clearing) "正在清除…" else "清除网站数据", style = type.bodyLarge, color = colors.error)
                    Text("清除 Cookie 和本地存储，可能会退出登录", style = type.bodyMedium,
                        color = colors.onSurfaceVariant)
                }
            }
        }
        if (failed) Text("网页已变化或操作失败，请重新打开网站设置。", Modifier.padding(16.dp), color = colors.error)
    }
    chosen?.let { feature ->
        val value = current.values[feature]
        if (value == null) {
            LaunchedEffect(feature) { closeChoice() }
            return@let
        }
        val privateNotifications = privateMode && feature == SiteFeature.NOTIFICATIONS
        val explanation = when {
            privateNotifications -> "无痕标签页不接收网站通知。"
            current.connection != Connection.ENCRYPTED -> "连接未加密或不安全，无法授予新权限。"
            feature == SiteFeature.CLIPBOARD -> "允许后，网站可以读取剪贴板中的文字。"
            feature == SiteFeature.LOCATION -> "选择「允许」只会共享大致位置。"
            feature == SiteFeature.LOCAL_NETWORK -> "可连接同一网络中的设备，例如路由器。"
            feature == SiteFeature.LOOPBACK_NETWORK -> "可连接本机上运行的服务。"
            else -> null
        }
        val summary = listOfNotNull(current.key.origin, explanation).joinToString("\n")
        BrowserChoiceSheet(feature.label, ::closeChoice, summary) { finish ->
            val allow = if (privateMode) "在无痕窗口中允许" else "允许此网站"
            val choices = if (privateNotifications) {
                listOf(SiteRule.INHERIT to if (value.defaultRule == SiteRule.BLOCK)
                    "跟随默认（拒绝并提示）" else "跟随默认设置", SiteRule.BLOCK to "拒绝，不再提示")
            } else siteChoices(feature, value.defaultRule, value.rule, allow.takeIf {
                current.connection == Connection.ENCRYPTED || value.rule == SiteRule.ALLOW
            })
            for ((rule, label) in choices) {
                DialogChoice(label, value.rule == rule) {
                    finish {
                        chosen = null
                        if (value.rule != rule || !value.systemGranted) chooseRule(feature, rule)
                    }
                }
            }
        }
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
                }, destructive = true, closeOnClick = true) { Text("清除") }
            },
            dismissButton = { Action(onClick = { clearConfirm = false }) { Text("取消") } })
    }
}

internal val SiteFeature.label get() = when (this) {
    SiteFeature.DESKTOP -> "始终使用电脑版"
    SiteFeature.SCRIPT -> "JavaScript"
    SiteFeature.SOUND -> "声音"
    SiteFeature.AUTO_DARK -> "自动深色网页"
    SiteFeature.IMAGES -> "图片"
    SiteFeature.POPUPS -> "弹出式窗口"
    SiteFeature.SENSORS -> "运动与方向"
    SiteFeature.LOCATION -> "位置"
    SiteFeature.CAMERA -> "摄像头"
    SiteFeature.MICROPHONE -> "麦克风"
    SiteFeature.CLIPBOARD -> "读取剪贴板"
    SiteFeature.NOTIFICATIONS -> "网站通知"
    SiteFeature.LOCAL_NETWORK -> "本地网络设备"
    SiteFeature.LOOPBACK_NETWORK -> "本机上的服务"
}

private fun SiteValue.status(privateNotifications: Boolean): String = when {
    privateNotifications -> if (rule == SiteRule.BLOCK) "已拒绝" else "无痕模式不接收"
    enabled && !systemGranted -> "系统未授权"
    rule == SiteRule.INHERIT && asks -> "默认询问"
    rule == SiteRule.INHERIT -> if (enabled) "默认允许" else "默认拒绝"
    asks -> "使用时询问"
    enabled -> "已允许"
    else -> "已拒绝"
}

/** A section label owns its own spacing. Unlabelled sibling cards share this gap. */
@Composable
private fun NextSiteGroup(content: @Composable ColumnScope.() -> Unit) {
    Spacer(Modifier.height(12.dp))
    DialogGroup(content)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PageControl(feature: SiteFeature, value: SiteValue, change: (SiteRule) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Row(Modifier.fillMaxWidth().toggleable(value.enabled, role = Role.Switch) {
        change(if (it) SiteRule.ALLOW else SiteRule.BLOCK)
    }.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.align(Alignment.CenterVertically).padding(vertical = 6.dp)) {
                Text(feature.label, style = type.bodyLarge)
                when (feature) {
                    SiteFeature.DESKTOP -> Text(if (value.enabled) "请求桌面版网页" else "使用手机版网页",
                        style = type.bodySmall, color = colors.onSurfaceVariant)
                    SiteFeature.AUTO_DARK -> Text(if (value.enabled) "深色模式下转换浅色网页" else "使用网站原有配色",
                        style = type.bodySmall, color = colors.onSurfaceVariant)
                    else -> Unit
                }
            }
            if (value.rule != SiteRule.INHERIT) {
                TextButton(onClick = { change(SiteRule.INHERIT) }, modifier = Modifier.align(Alignment.CenterVertically)) {
                    Text("恢复默认", style = type.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
        }
        BrowserSwitch(value.enabled, onCheckedChange = null)
    }
}

@Composable
private fun WebsiteDetails(address: String, site: SiteControls, connection: String, browser: BrowserWindow,
    dismiss: () -> Unit) {
    val https = address.startsWith("https://")
    var ready by remember(site, address) { mutableStateOf(false) }
    val certificate by produceState<CertificateInfo?>(null, site, address) {
        val source = if (https) browser.siteCertificate(site.key, address) else null
        if (source != null) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { source.read() }
        ready = true
    }
    BrowserSheet("网站详情", dismiss, inset = 0.dp) {
        androidx.compose.foundation.text.selection.SelectionContainer {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(connection)
                @Composable fun field(label: String, text: String) {
                    Column {
                        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(text, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                field("完整网址", address)
                if (https) {
                    HorizontalDivider()
                    val cert = certificate
                    if (cert == null) Text(if (ready) "未能读取当前连接的证书。" else "正在读取证书…")
                    else {
                        val formatter = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM,
                            java.text.DateFormat.SHORT)
                        field("证书持有者", cert.subject)
                        field("签发机构", cert.issuer)
                        field("有效期", formatter.format(java.util.Date(cert.validFrom)) + " 至 " +
                            formatter.format(java.util.Date(cert.validUntil)))
                        field("SHA-256 指纹", cert.fingerprint)
                    }
                }
            }
        }
    }
}
