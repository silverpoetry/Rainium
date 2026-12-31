package silverpoetry.rainium.window

import silverpoetry.rainium.browser.ExtensionReview

private val permissionNames = mapOf(
    "storage" to "保存扩展数据",
    "fontSettings" to "查看和更改网页字体",
    "unlimitedStorage" to "保存不受容量配额限制的扩展数据",
    "contextMenus" to "注册扩展菜单项，浏览器长按菜单不显示",
    "offscreen" to "运行不可见的扩展页面",
    "sidePanel" to "请求打开侧栏，部分侧栏功能在手机上不可用",
    "declarativeNetRequestWithHostAccess" to "按规则修改获准网站的请求",
    "declarativeNetRequestFeedback" to "查看规则匹配结果",
    "tabs" to "读取标签页的网址和标题",
    "activeTab" to "点击扩展时临时访问当前网页",
    "history" to "读取和修改浏览记录",
    "bookmarks" to "读取和修改书签",
    "downloads" to "管理下载任务",
    "cookies" to "读取和修改获准网站的 Cookie",
    "scripting" to "在允许访问的网站上运行脚本或更改样式",
    "clipboardRead" to "读取剪贴板",
    "clipboardWrite" to "写入剪贴板",
    "notifications" to "发送通知",
    "proxy" to "更改代理设置",
    "declarativeNetRequest" to "按规则拦截或调整网络请求",
    "webRequest" to "查看获准网站的网络请求",
    "management" to "管理其他扩展",
    "webRequestBlocking" to "拦截或更改网络请求",
    "webNavigation" to "查看网页的导航过程",
    "alarms" to "安排定时任务",
    "idle" to "获知设备是否空闲",
    "nativeMessaging" to "与本机程序通信",
    "browsingData" to "清除浏览器数据",
    "sessions" to "查看最近关闭的标签页",
    "favicon" to "访问网站图标",
    "tabGroups" to "管理标签组",
    "privacy" to "更改隐私设置",
    "debugger" to "调试网页并访问网页数据",
    "tabCapture" to "捕获标签页的影音内容",
    "desktopCapture" to "请求捕获屏幕内容",
    "identity" to "请求身份验证",
    "userScripts" to "在获准网站运行用户脚本",
    "contentSettings" to "修改网站权限设置",
    "search" to "使用默认搜索引擎",
    "topSites" to "读取常用网站",
    "commands" to "注册快捷键",
    "geolocation" to "获取你的位置信息",
    "identity.email" to "获取当前账号的邮箱地址",
    "downloads.open" to "打开已下载的文件",
    "downloads.shelf" to "控制下载栏的显示",
    "downloads.ui" to "控制下载提示的显示",
    "pageCapture" to "将网页保存为单个文件",
    "readingList" to "查看和修改阅读清单",
    "webRequestAuthProvider" to "响应网站或代理的登录请求",
    "declarativeContent" to "根据网页内容决定何时运行",
    "power" to "阻止设备进入休眠",
    "background" to "在后台运行",
    "gcm" to "接收推送消息",
    "tts" to "朗读文字",
    "ttsEngine" to "提供文字转语音服务",
    "system.cpu" to "查看处理器信息",
    "system.memory" to "查看内存信息",
    "system.display" to "查看显示设备信息",
    "devtools" to "在开发者工具中添加功能",
    "fileSystem.directory" to "访问你选择的文件夹",
    "fileSystem.retainEntries" to "保留对所选文件的访问权限",
    "fileSystem.write" to "写入你选择的文件",
    "publicSuffix" to "识别网站的公共域名后缀",
    "runtime" to "使用扩展运行环境",
    "plugin" to "使用插件功能",
    "newTabPageOverride" to "替换新标签页",
    "homepage" to "更改主页",
    "searchProvider" to "更改默认搜索引擎",
    "startupPages" to "更改启动时打开的网页",
)

internal fun permissionSummary(id: String) = permissionNames[id] ?: id

internal fun permissionLabel(id: String) = permissionNames[id]?.let { "$it（$id）" } ?: id

internal fun siteLabel(pattern: String) = when (pattern) {
    "<all_urls>" -> "所有支持的网址（<all_urls>）"
    "*://*/*" -> "所有 HTTP 和 HTTPS 网站（*://*/*）"
    "https://*/*" -> "所有 HTTPS 网站（https://*/*）"
    "http://*/*" -> "所有 HTTP 网站（http://*/*）"
    else -> pattern
}

fun ExtensionReview.installationDetails(): List<String> = buildList {
    add("$name  $version")
    val signer = signerId
    if (signer == null) add("本地 ZIP 未签名。请只安装来源可信的扩展。")
    else {
        add("CRX3 签名已验证")
        add("签名 ID　" + signer)
        add("作为本地扩展安装，需手动更新。请核对权限，签名不代表内容安全。")
    }
    fun section(label: String, values: List<String>) {
        if (values.isNotEmpty()) add(label + "\n" + values.joinToString("\n"))
    }
    section("申请的权限", requiredPermissions.map(::permissionLabel))
    section("申请访问的网站", requiredHosts.map(::siteLabel))
    contentScriptScopes.forEachIndexed { index, rule ->
        val title = if (contentScriptScopes.size == 1) "自动运行的页面" else "自动运行的页面 · 规则 " + (index + 1)
        section(title, buildList {
            addAll(rule.matches.map(::siteLabel))
            rule.includeGlobs.forEach { add("还需匹配  $it") }
            rule.excluded.forEach { add("排除  $it") }
            rule.excludeGlobs.forEach { add("排除  $it") }
            if (rule.allFrames) add("包括匹配的子框架")
            if (rule.relatedFrames) add("包括由匹配来源创建的关联页面")
            else if (rule.blankFrames) add("包括关联的空白页面")
        })
    }
    section("可选权限", optionalPermissions.map(::permissionLabel))
    section("可选网站访问权限", optionalHosts.map(::siteLabel))
}
