package silverpoetry.rainium.window

import silverpoetry.rainium.browser.ExtensionReview

private val permissionNames = mapOf(
    "storage" to "保存扩展数据",
    "contextMenus" to "注册扩展菜单项，浏览器长按菜单不显示",
    "offscreen" to "运行不可见的扩展页面",
    "sidePanel" to "请求桌面侧栏，当前内核不支持",
    "declarativeNetRequestWithHostAccess" to "按规则修改获准网站的请求",
    "declarativeNetRequestFeedback" to "查看规则匹配结果",
    "tabs" to "读取标签页的网址和标题",
    "activeTab" to "点用扩展时临时访问当前网页",
    "history" to "读取和修改浏览记录",
    "bookmarks" to "读取和修改书签",
    "downloads" to "管理下载任务",
    "cookies" to "读取和修改获准网站的 Cookie",
    "scripting" to "在获准网页中运行脚本或修改样式",
    "clipboardRead" to "读取剪贴板",
    "clipboardWrite" to "写入剪贴板",
    "notifications" to "发送通知",
    "proxy" to "更改代理设置",
    "declarativeNetRequest" to "按规则拦截或调整网络请求",
    "webRequest" to "查看获准网站的网络请求",
    "management" to "管理其他扩展",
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
