package silverpoetry.rainium.window

import android.Manifest.permission
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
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
    var more by remember(current.key) { mutableStateOf(false) }
    var pending by remember(current.key) { mutableStateOf<SiteFeature?>(null) }
    var systemDenied by remember(current.key) { mutableStateOf(false) }
    var denied by remember(current.key) { mutableStateOf(false) }
    var changedPermissions by remember(current.key) { mutableStateOf(false) }
    val reload = cleared || changedPermissions || listOf(SiteFeature.SCRIPT, SiteFeature.IMAGES, SiteFeature.SENSORS).any {
        current.values[it]?.enabled != initial.values[it]?.enabled
    }
    fun apply(feature: SiteFeature, rule: SiteRule) {
        denied = false
        systemDenied = false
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
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val feature = pending ?: return@rememberLauncherForActivityResult
        pending = null
        // Re-read both the origin and the OS grant after the activity resumes.
        val latest = browser.siteControls(initial.key)
        when {
            latest == null -> failed = true
            latest.values[feature]?.systemGranted == true -> apply(feature, SiteRule.ALLOW)
            else -> systemDenied = true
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
    fun stop() {
        browser.siteAction(current.key, SiteAction.StopCapture) {
            failed = it != SiteActionResult.FINISHED
            if (!failed) browser.siteControls(current.key)?.let { latest -> current = latest }
        }
    }

    fun closeChoice() {
        chosen = null
        if (focus != null) dismiss()
    }
    // A denial opens the relevant decision directly, without stacking two panels.
    if (focus != null && chosen == null && pending == null && !failed && !denied && !systemDenied) {
        LaunchedEffect(Unit) { dismiss() }
        return
    }
    if (focus == null || failed || denied || systemDenied) AdaptivePanel("网站设置", dismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 12.dp)) {
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).browserVerticalScroll(rememberScrollState())) {
                Text(if (privateMode) "无痕网站设置" else "网站设置",
                    style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                val origin = initial.key.origin
                val connectionInfo = initial.failure?.description ?: when (initial.connection) {
                    Connection.ENCRYPTED -> "连接已加密，证书有效。"
                    Connection.HTTP -> "使用 HTTP 连接，传输内容未加密。"
                    Connection.WARNING -> "网页中含有不安全的内容。"
                    Connection.DANGEROUS -> "连接不安全，请勿输入密码或付款信息。"
                    Connection.UNKNOWN -> "暂时无法确认连接安全性。"
                }
                Row(Modifier.fillMaxWidth().clickable(onClickLabel = "查看网址和证书") { details = true }
                    .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(if (origin.startsWith("http://")) origin.removeSuffix(":80") else origin.removeSuffix(":443"),
                            style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
                        Text(connectionInfo, style = MaterialTheme.typography.bodySmall,
                            color = if (initial.connection == Connection.ENCRYPTED) MaterialTheme.colorScheme.onSurfaceVariant
                                else MaterialTheme.colorScheme.error)
                    }
                    Icon(androidx.compose.material.icons.Icons.AutoMirrored.Outlined.KeyboardArrowRight, "网站详情")
                }
                if (details) WebsiteDetails(address, initial, connectionInfo, browser) { details = false }
                val add = listOf(BrowserCommand.SAVE_BOOKMARK, BrowserCommand.PIN_HOME, BrowserCommand.PIN_DESKTOP)
                    .filter { commands.enabled(it) }
                if (add.isNotEmpty()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (tool in add) TextButton(onClick = { run(tool) }, modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 8.dp)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            ToolbarGlyph(tool)
                            Text(when (tool) {
                                BrowserCommand.SAVE_BOOKMARK -> "添加书签"
                                BrowserCommand.PIN_HOME -> "添加到主页"
                                else -> "添加到桌面"
                            }, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                if (current.capturing.isNotEmpty() || current.sharingScreen) {
                    val devices = current.capturing.map { it.label } + listOfNotNull("当前标签页".takeIf { current.sharingScreen })
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("正在使用" + devices.joinToString("、"), Modifier.weight(1f))
                        TextButton(onClick = ::stop) { Text("停止共享") }
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                val uncommon = secondaryPermissions
                for ((feature, value) in current.values) {
                    if (feature in uncommon) continue
                    if (feature == current.values.keys.firstOrNull { it.permission && it !in uncommon }) {
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        Text("网站权限", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    SiteRuleRow(feature, value, privateMode, { chosen = feature }) { apply(feature, it) }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                val extra = current.values.filterKeys { it in uncommon }
                if (extra.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().clickable { more = !more }.heightIn(min = 60.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("更多权限", style = MaterialTheme.typography.bodyLarge)
                            if (!more) Text(extra.keys.joinToString("、") { it.label },
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(if (more) "收起" else "展开", color = MaterialTheme.colorScheme.primary)
                    }
                    if (more) for ((feature, value) in extra) {
                        SiteRuleRow(feature, value, privateMode, { chosen = feature }) { apply(feature, it) }
                    }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                }
                if (cleared) {
                    Text("已请求清除此网站的数据。重新加载后检查登录状态。", style = MaterialTheme.typography.bodySmall)
                } else if (!privateMode) {
                    TextButton(onClick = { clearConfirm = true }, enabled = !clearing) {
                        Text(if (clearing) "正在清除…" else "清除网站数据", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            if (systemDenied) {
                Text("系统未授权，网站权限未更改。", color = MaterialTheme.colorScheme.error)
                TextButton(onClick = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null))) }.onFailure { failed = true }
                }) { Text("打开系统设置") }
            }
            if (denied) Text(if (current.connection == Connection.ENCRYPTED) "无法允许此项访问，请检查系统权限。"
                else "请通过 HTTPS 访问后再授权。", color = MaterialTheme.colorScheme.error)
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
        BrowserDialog(onDismissRequest = ::closeChoice, title = { Text(feature.label) },
            bodyScrolls = true, text = {
                Column(Modifier.browserVerticalScroll(rememberScrollState())) {
                    Text(current.key.origin, style = MaterialTheme.typography.bodyMedium)
                    val summary = when (feature) {
                        SiteFeature.CLIPBOARD -> "允许后，网站可以读取剪贴板中的文字。"
                        SiteFeature.LOCATION -> "选择「允许」只会共享大致位置。"
                        SiteFeature.LOCAL_NETWORK -> "可连接同一网络中的设备，例如路由器。"
                        SiteFeature.LOOPBACK_NETWORK -> "可连接本机上运行的服务。"
                        else -> null
                    }
                    if (summary != null && current.connection == Connection.ENCRYPTED) Text(summary, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    val allow = if (privateMode)
                        "在无痕窗口中允许" else "允许此网站"
                    val choices = if (privateMode && feature == SiteFeature.NOTIFICATIONS) {
                        Text("无痕标签页不接收网站通知。", style = MaterialTheme.typography.bodySmall)
                        listOf(SiteRule.INHERIT to if (value.defaultRule == SiteRule.BLOCK)
                            "跟随默认（拒绝并提示）" else "跟随默认设置", SiteRule.BLOCK to "拒绝，不再提示")
                    } else siteChoices(feature, value.defaultRule, value.rule, allow.takeIf {
                        current.connection == Connection.ENCRYPTED || value.rule == SiteRule.ALLOW
                    })
                    for ((rule, label) in choices) {
                        DialogChoice(label, value.rule == rule) {
                            chosen = null
                            if (value.rule != rule || !value.systemGranted) chooseRule(feature, rule)
                        }
                    }
                }
            }, confirmButton = { Action(onClick = ::closeChoice) { Text("取消") } })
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
    SiteFeature.LOCATION -> "位置"
    SiteFeature.CAMERA -> "摄像头"
    SiteFeature.MICROPHONE -> "麦克风"
    SiteFeature.CLIPBOARD -> "读取剪贴板"
    SiteFeature.NOTIFICATIONS -> "网站通知"
    SiteFeature.LOCAL_NETWORK -> "本地网络设备"
    SiteFeature.LOOPBACK_NETWORK -> "本机上的服务"
}

@Composable
private fun SiteRuleRow(feature: SiteFeature, value: SiteValue, privateMode: Boolean, choose: () -> Unit, change: (SiteRule) -> Unit) {
    val policy = when {
        feature == SiteFeature.AUTO_DARK -> when {
            value.rule == SiteRule.INHERIT && value.enabled -> "跟随设置 · 浅色网页转深色"
            value.rule == SiteRule.INHERIT -> "跟随设置 · 仅用网站配色"
            value.enabled -> "系统开启深色模式时转为深色"
            else -> "仅用网站配色"
        }
        privateMode && feature == SiteFeature.NOTIFICATIONS && value.rule != SiteRule.BLOCK -> "无痕标签页不接收通知"
        value.asks -> "使用时询问"
        value.rule == SiteRule.INHERIT -> if (value.enabled) "默认允许" else "默认拒绝"
        value.rule == SiteRule.BLOCK -> "已拒绝，不再提示"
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
    BrowserDialog(onDismissRequest = dismiss, title = { Text("网站详情") }, bodyScrolls = true, text = {
        androidx.compose.foundation.text.selection.SelectionContainer {
            Column(Modifier.fillMaxWidth().browserVerticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(connection)
                @Composable fun field(label: String, text: String) {
                    Column {
                        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text(text, style = MaterialTheme.typography.bodyMedium)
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
    }, confirmButton = { TextButton(dismiss) { Text("完成") } })
}
