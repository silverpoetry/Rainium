package silverpoetry.rainium.browser

/** Transient data from the parsed installation prompt, never from page script. */
class InstallConsent(
    val id: String, val version: String, val pixels: IntArray,
    val apis: List<String>, val sites: List<String>, val canWithhold: Boolean,
    val privateAccess: Boolean, val guardMillis: Long,
)

/** The meter represents breadth of access, not reputation or a safety verdict. */
enum class AccessScope {
    LIMITED, SENSITIVE, BROAD;

    companion object {
        private val local = setOf("storage", "alarms", "unlimitedStorage", "contextMenus",
            "offscreen", "sidePanel", "notifications", "idle", "fontSettings", "background")
        private val broad = setOf("proxy", "debugger", "management", "nativeMessaging",
            "history", "browsingData", "webRequestBlocking", "tabCapture", "desktopCapture")
        fun of(apis: Collection<String>, sites: Collection<String>): AccessScope = when {
            sites.any { it == "<all_urls>" || it.substringAfter("://", "").substringBefore('/') == "*" }
                || apis.any(broad::contains) -> BROAD
            sites.isNotEmpty() || apis.any { it !in local } -> SENSITIVE
            else -> LIMITED
        }
    }
}
