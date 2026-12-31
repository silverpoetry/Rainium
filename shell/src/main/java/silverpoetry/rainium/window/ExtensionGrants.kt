package silverpoetry.rainium.window

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.design.BrowserDialog
import silverpoetry.rainium.design.BrowserField

internal val ManagedExtension.sourceLabel get() = when (source) {
    "chrome" -> "Chrome 网上应用店"
    "edge" -> "Microsoft Edge 加载项"
    "local" -> "本地文件"
    "directory" -> "开发者目录"
    "policy" -> "由管理员安装"
    "bundled" -> "随浏览器提供"
    else -> "来源未记录"
}

internal val ManagedExtension.stoppedLabel get() = when (stopped) {
    "permissions" -> "更新后需要确认新增权限"
    "terminated" -> "扩展意外停止"
    "unverified" -> "无法验证扩展来源"
    "blocked" -> "出于安全原因已被阻止"
    "policy" -> "管理员已限制此扩展"
    "update" -> "管理员要求更新此扩展"
    "manifest" -> "此版本的扩展已不受支持"
    "developer" -> "开发者模式已关闭"
    "corrupt" -> "扩展文件损坏"
    "parent" -> "需要监护人批准"
    "another" -> "已被其他扩展停用"
    "reloading" -> "正在重新加载"
    "user" -> "已停用"
    else -> if (enabled) "" else "扩展不可用"
}

@Composable
internal fun ExtensionRecovery(manager: ExtensionManager, entry: ManagedExtension,
    updates: () -> Unit, close: () -> Unit) {
    val message = entry.warning
    val needsHelp = entry.stopped !in setOf("", "user", "reloading")
    if (!needsHelp && message.isEmpty()) return
    SettingsGroup("") {
        if (message.isNotBlank()) Text(message, Modifier.padding(16.dp),
            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        if (needsHelp) {
            when {
                entry.canReload -> SettingLink("重新加载", entry.stoppedLabel, R.drawable.ic_refresh, !manager.busy) {
                    manager.perform { manager.actions.changeExtension(entry.item, ExtensionChange.RELOAD) }
                }
                entry.stopped == "update" -> SettingLink("检查更新", entry.stoppedLabel, R.drawable.ic_refresh, action = updates)
                entry.stopped in setOf("permissions", "developer", "corrupt", "another", "other") ->
                    SettingLink(when (entry.stopped) {
                        "permissions" -> "查看新增权限"
                        "developer" -> "扩展开发工具"
                        else -> "查看处理选项"
                    }, entry.stoppedLabel, R.drawable.ic_tune) {
                        if (manager.actions.extensionTools()) close() else manager.error = "请在普通标签页中打开"
                    }
                else -> Text(entry.stoppedLabel, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
internal fun ExtensionGrants(manager: ExtensionManager, entry: ManagedExtension) {
    val enabled = entry.canManage && !manager.busy
    fun update(action: ExtensionChange) = manager.perform { manager.actions.changeExtension(entry.item, action) }
    var mode by remember(entry.item.id, entry.item.version) { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    val site = entry.siteAccess
    if (site != null || entry.userScripts != null || entry.fileAccess != null) {
        SettingsGroup("访问权限") {
            if (site != null) {
                val caption = when (site) {
                    HostAccess.CLICK -> "点击扩展时"
                    HostAccess.SPECIFIC -> "指定网站（${entry.grantedSites.size}）"
                    HostAccess.ALL -> "所有申请的网站"
                }
                SettingLink("网站访问", caption, R.drawable.ic_globe, enabled) { mode = "sites" }
                if (site == HostAccess.SPECIFIC) {
                    entry.grantedSites.sorted().forEach { pattern ->
                        SettingLink(pattern.removeSuffix("/*"), "移除访问权限", R.drawable.ic_globe, enabled) {
                            target = pattern
                            mode = "forget"
                        }
                    }
                    TextButton({ mode = "add" }, Modifier.padding(horizontal = 10.dp), enabled = enabled) {
                        Text("添加网站")
                    }
                }
            }
            entry.userScripts?.let {
                SettingsToggle("允许运行用户脚本", if (it) "仍受网站访问范围限制" else "仅为信任的扩展开启", it, enabled) {
                    on -> update(ExtensionChange.script(on))
                }
            }
            entry.fileAccess?.let {
                SettingsToggle("访问本地文件网址", "允许读取在浏览器中打开的本地文件", it, enabled) {
                    on -> update(ExtensionChange.file(on))
                }
            }
        }
    }
    val revocable = entry.grantedOptional - entry.required
    if (revocable.isNotEmpty()) SettingsGroup("已允许的可选权限") {
        revocable.sorted().forEach { api ->
            SettingLink(permissionSummary(api), "撤销授权", R.drawable.ic_private, enabled) {
                target = api
                mode = "revoke"
            }
        }
    }
    if (!enabled) return
    fun dismiss() { mode = "" }
    when (mode) {
        "sites" -> BrowserDialog(onDismissRequest = ::dismiss, title = { Text("网站访问") },
            text = {
                Column {
                    for ((option, title) in listOf(HostAccess.CLICK to "点击扩展时",
                        HostAccess.SPECIFIC to "指定网站", HostAccess.ALL to "所有申请的网站")) {
                        SettingLink(title, "", R.drawable.ic_globe, selected = site == option, arrow = false) {
                            dismiss()
                            if (site != option) when (option) {
                                HostAccess.SPECIFIC -> mode = "add"
                                HostAccess.ALL -> update(ExtensionChange.ALL)
                                HostAccess.CLICK -> update(ExtensionChange.CLICK)
                            }
                        }
                    }
                }
            }, confirmButton = { TextButton(::dismiss) { Text("取消") } })
        "add" -> {
            var url by remember { mutableStateOf("") }
            val change = ExtensionChange.grant(url)
            BrowserDialog(onDismissRequest = ::dismiss, title = { Text("添加网站") },
                text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BrowserField(url, { url = it.take(2048) }, Modifier.fillMaxWidth(),
                        singleLine = true, label = "网站地址", isError = url.isNotBlank() && change == null)
                    Text("填写域名或完整来源，例如 https://example.com。只允许扩展申请范围内的网站。",
                        style = MaterialTheme.typography.bodySmall)
                } },
                dismissButton = { TextButton(::dismiss) { Text("取消") } },
                confirmButton = { Action(onClick = {
                    if (change != null) { dismiss(); update(change) }
                }, enabled = change != null, prominent = true) { Text("允许访问") } })
        }
        "forget", "revoke" -> {
            val host = mode == "forget"
            BrowserDialog(onDismissRequest = ::dismiss, title = { Text(if (host) "移除网站？" else "撤销权限？") },
                text = { Text(if (host) target else permissionSummary(target)) },
                dismissButton = { TextButton(::dismiss) { Text("取消") } },
                confirmButton = { Action(onClick = {
                    dismiss()
                    update(if (host) ExtensionChange.forget(target) else ExtensionChange.revoke(target))
                }, prominent = true) { Text(if (host) "移除" else "撤销") } })
        }
    }
}
