package silverpoetry.rainium.window

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.ExtensionReview

/** Summaries describe requests. Only Chromium can grant them. The original patterns remain available. */
@Composable
internal fun SignedExtensionDetails(review: ExtensionReview, duplicate: Boolean, full: List<String>) {
    var expanded by remember(review) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(review.name, style = MaterialTheme.typography.titleMedium, color = colors.onSurface,
            maxLines = if (expanded) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Outlined.VerifiedUser, null, Modifier.size(18.dp), tint = colors.primary)
            Text((if (review.matchesListing) "Edge 商店 ID 匹配" else "CRX3 签名已验证") +
                "  ·  " + review.version, style = MaterialTheme.typography.labelLarge)
        }
    }
    if (duplicate) Text("已启用同名或同一签名的扩展。继续可能安装多份，影响网页显示。",
        color = colors.error, style = MaterialTheme.typography.bodyMedium)
    val risks = remember(review) { review.requestSummary() }
    if (risks.isNotEmpty()) Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("申请的访问权限", style = MaterialTheme.typography.labelLarge, color = colors.primary)
            for (note in risks) Text(note, style = MaterialTheme.typography.bodyMedium)
        }
    }
    Text("作为本地扩展安装，需手动更新。请只安装你信任的扩展。", style = MaterialTheme.typography.bodyMedium)
    if ("sidePanel" in review.requiredPermissions)
        Text("桌面侧栏在此版本不可用。", style = MaterialTheme.typography.bodySmall)
    TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(horizontal = 4.dp)) {
        Text(if (expanded) "收起详情" else "查看全部权限和签名")
        Spacer(Modifier.width(6.dp))
        Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
    }
    if (expanded) {
        HorizontalDivider()
        for (detail in full) Text(detail, style = MaterialTheme.typography.bodyMedium)
    }
}

internal fun ExtensionReview.requestSummary(): List<String> = buildList {
    val pages = requiredHosts + contentScriptScopes.flatMap { it.matches }
    when {
        "<all_urls>" in pages || "*://*/*" in pages ||
            "https://*/*" in pages && "http://*/*" in pages -> add("读取和更改匹配的网页，范围包括所有网站")
        pages.isNotEmpty() -> add("访问指定网站并在匹配的页面上运行，详见下方权限")
        "activeTab" in requiredPermissions -> add("点用时临时访问当前网页")
    }
    val actions = requiredPermissions.toSet()
    if (actions.any { it.startsWith("declarativeNetRequest") || it == "webRequestBlocking" })
        add("按规则拦截或修改网络请求")
    else if ("webRequest" in actions) add("查看匹配网站的网络请求")
    val sensitive = mapOf("downloads" to "管理下载", "history" to "访问历史记录", "cookies" to "访问网站 Cookie",
        "bookmarks" to "访问书签", "tabs" to "读取标签页信息", "management" to "管理其他扩展",
        "proxy" to "更改代理", "clipboardRead" to "读取剪贴板", "clipboardWrite" to "写入剪贴板",
        "nativeMessaging" to "与本机程序通信", "debugger" to "访问浏览器调试接口")
    val noted = actions.mapNotNull { sensitive[it] }
    if (noted.isNotEmpty()) add(noted.joinToString("、"))
    if ("storage" in actions) add("在本机保存扩展数据")
    if (isEmpty() && actions.isNotEmpty()) add("申请 " + actions.size + " 项权限，安装前请查看全部权限")
    if (optionalPermissions.isNotEmpty() || optionalHosts.isNotEmpty()) add("包含可选权限，可能在使用时另行申请")
}
