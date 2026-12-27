package silverpoetry.rainium.browser

import silverpoetry.rainium.address.WebAddress
import java.net.URI

/** Explicit store navigation. A detail URL is not permission to install or execute anything. */
enum class ExtensionCatalog(val label: String, val url: String) {
    CHROME("Chrome 网上应用店", "https://chromewebstore.google.com/category/extensions?hl=zh-CN"),
    EDGE("Microsoft Edge 加载项", "https://microsoftedge.microsoft.com/addons/Microsoft-Edge-Extensions-Home?hl=zh-CN");

    val domain: String = requireNotNull(WebAddress.parse(url)).host

    companion object {
        private val extensionId = Regex("[a-p]{32}")

        @JvmStatic fun identify(address: String): ExtensionCatalog? {
            val parsed = WebAddress.parse(address)?.takeIf { it.secure && it.port == 443 } ?: return null
            val path = URI(parsed.value).rawPath.orEmpty()
            return when {
                parsed.host == CHROME.domain -> CHROME
                parsed.host == "chrome.google.com" && path.startsWith("/webstore/") -> CHROME
                parsed.host == EDGE.domain && path.startsWith("/addons/") -> EDGE
                else -> null
            }
        }

        @JvmStatic fun detailId(address: String): String? {
            val catalog = identify(address) ?: return null
            val path = URI(checkNotNull(WebAddress.parse(address)).value).rawPath.orEmpty()
            val prefix = when (catalog) {
                CHROME -> if (path.startsWith("/webstore/")) "/webstore/detail/" else "/detail/"
                EDGE -> "/addons/detail/"
            }
            if (!path.startsWith(prefix)) return null
            return path.trimEnd('/').substringAfterLast('/').takeIf(extensionId::matches)
        }
    }
}

/** Text supplied by a native store prompt can contain author-controlled extension names.
 * Keep names separate from our source label and never imply we received an empty permission list. */
object ExtensionConfirmation {
    private val space = Regex("[\\p{Cc}\\p{Cf}\\s]+")
    private fun clean(text: String?, max: Int): String? =
        text?.takeIf { it.length <= 2048 }?.replace(space, " ")?.trim()?.takeIf { it.length in 1..max }

    @JvmStatic fun prompt(
        address: String, title: String?, positive: String?, negative: String?,
        respond: java.util.function.Consumer<Boolean?>,
    ): BrowserPrompt? {
        val source = if (address.startsWith("chrome://extensions/")) "扩展管理"
            else ExtensionCatalog.identify(address)?.label ?: WebAddress.parse(address)
                ?.takeIf { it.secure }?.authority ?: return null
        val label = clean(title, 512) ?: return null
        val accept = clean(positive, 64) ?: return null
        val cancel = clean(negative, 64) ?: "取消"
        val id = ExtensionCatalog.detailId(address)
        return BrowserPrompt(label, buildList {
            add("来源 · " + source)
            add("扩展可能读取和更改网页内容。请核对商店页面的权限和发布者，确认信任后再添加。")
            if (id != null) add("扩展 ID　" + id)
        }, accept, cancel, null, false) { decision, _ -> respond.accept(decision) }
    }
}
