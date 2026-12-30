package silverpoetry.rainium.browser

import silverpoetry.rainium.address.WebAddress

/** An explicit app-opening decision is local to one web origin, protocol and recipient.
 * Neither deep link, account, page path, link query nor referrer belongs in this key. */
data class AppLink(val origin: String, val scheme: String, val recipient: String) {
    init {
        require(WebAddress.parse(origin)?.origin == origin && origin.length <= 384)
        require(validScheme(scheme) && (recipient.isEmpty() || validPackage(recipient)))
    }
    val storageKey get() = "$origin|$scheme|$recipient"
    override fun toString() = "AppLink"
    companion object {
        /**
         * A browser alternative is offered only after a user-initiated external launch failed.
         * Never turn an external link into a silent local-network request or a protocol downgrade.
         */
        fun webAlternative(source: WebAddress?, raw: String?): WebAddress? {
            if (source == null || raw == null) return null
            val destination = WebAddress.parse(raw) ?: return null
            if (destination.value == source.value) return null
            if (source.origin == destination.origin) return destination
            return destination.takeIf { it.secure && !it.localNetwork && !it.loopback }
        }

        fun validScheme(value: String) = protocol.matches(value)
        fun validPackage(value: String) = value.length <= 255 && packageId.matches(value)

        private val protocol = Regex("[a-z][a-z0-9+.-]{0,63}")
        private val packageId = Regex("[a-zA-Z][a-zA-Z0-9_]*(?:[.][a-zA-Z][a-zA-Z0-9_]*)*")
    }
}

data class AppDecision(val link: AppLink, val choice: SiteRule, val installed: Long, val modified: Long) {
    init {
        require((choice == SiteRule.ALLOW || choice == SiteRule.BLOCK) && modified > 0 && installed >= 0)
        require(choice != SiteRule.ALLOW || (link.recipient.isNotBlank() && installed > 0))
    }
    fun applies(current: AppLink, firstInstall: Long, trusted: Boolean): Boolean =
        link == current && (choice == SiteRule.BLOCK || trusted && firstInstall == installed)

    val storageValue get() = "$choice|$installed|$modified"
    override fun toString() = "AppDecision($choice)"
    companion object {
        fun read(key: String, value: String): AppDecision? {
            if (key.length > 720 || value.length > 64) return null
            val fields = key.split('|')
            val parts = value.split('|')
            if (fields.size != 3 || parts.size != 3) return null
            return try {
                AppDecision(AppLink(fields[0], fields[1], fields[2]), SiteRule.valueOf(parts[0]),
                    parts[1].toLong(), parts[2].toLong())
            } catch (_: IllegalArgumentException) { null }
        }
    }
}

/** Regular profile only. Management can revoke or restrict. An allow requires an explicit page prompt. */
interface AppDecisions {
    fun find(link: AppLink): AppDecision?
    fun remember(entry: AppDecision)
    fun entries(): List<AppDecision>
    fun forget(entry: AppDecision): Boolean
    fun clearSince(since: Long)
}
