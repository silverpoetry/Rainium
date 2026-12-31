package silverpoetry.rainium.browser

/** A registry snapshot. Grants and extension metadata never enter a backup or a navigation argument. */
data class ExtensionInventory(val privateEnabled: Boolean, val items: List<ManagedExtension>) {
    companion object {
        private val switches = mapOf("" to null, "off" to false, "on" to true)
        private const val WIDTH = 23

        fun decode(rows: List<String>, installed: List<PrivateExtension>): ExtensionInventory? {
            val enabled = when (rows.firstOrNull()) {
                "on" -> true
                "off" -> false
                else -> return null
            }
            if ((rows.size - 1) % WIDTH != 0) return null
            val byId = installed.associateBy { it.id }
            val items = rows.drop(1).chunked(WIDTH).map { record ->
                val item = byId[record[0]] ?: return null
                if (item.version != record[1] || !record[2].all { it in "pdero" }) return null
                fun values(i: Int) = record[i].lineSequence().filter(String::isNotBlank).toSet()
                val choice = PrivateChoice.entries.firstOrNull { it.name.lowercase() == record[12] }
                    ?: return null
                if (item.supported && choice.resolve(enabled) != item.allowed) return null
                if (record[16] !in switches || record[17] !in switches) return null
                val access = HostAccess.entries.find { it.name.lowercase() == record[18] }
                if (access == null && record[18].isNotEmpty()) return null
                val sites = values(19)
                if ((access == HostAccess.SPECIFIC) != sites.isNotEmpty()) return null
                ManagedExtension(item, record[2], record[3], values(4), values(5), values(6),
                    values(7), values(8), values(9), values(10), values(11), choice, record[13], record[14], record[15],
                    switches[record[16]], switches[record[17]], access, sites, record[20], record[21], record[22])
            }
            if (items.map { it.item.id }.toSet() != byId.keys || items.size != byId.size) return null
            return ExtensionInventory(enabled, items.sortedBy { it.item.name.lowercase() })
        }
    }
}

enum class HostAccess { ALL, SPECIFIC, CLICK }

class ExtensionChange private constructor(val wire: String) {
    companion object {
        val ENABLE = ExtensionChange("enable")
        val DISABLE = ExtensionChange("disable")
        val REMOVE = ExtensionChange("remove")
        val INHERIT = ExtensionChange("inherit")
        val OPTIONS = ExtensionChange("options")
        val RELOAD = ExtensionChange("reload")
        val ALL = ExtensionChange("site_all")
        val CLICK = ExtensionChange("site_click")
        fun script(on: Boolean) = ExtensionChange(if (on) "script_on" else "script_off")
        fun file(on: Boolean) = ExtensionChange(if (on) "file_on" else "file_off")
        fun revoke(permission: String) = ExtensionChange("revoke:$permission")
        fun forget(pattern: String) = ExtensionChange("forget:$pattern")

        /** A new grant applies to one origin. Never silently widen a path or wildcard. */
        fun grant(input: String): ExtensionChange? {
            val text = input.trim().takeIf { it.isNotEmpty() && it.length <= 2048 } ?: return null
            val url = if ("://" in text) text else "https://$text"
            val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return null
            if (uri.scheme?.lowercase() !in setOf("https", "http") || uri.host.isNullOrBlank() ||
                uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null ||
                uri.rawPath !in setOf("", "/") || uri.port == 0 || uri.port > 65535 ||
                uri.rawAuthority.endsWith(':')) return null
            return ExtensionChange("grant:" + uri.toASCIIString())
        }
    }
}

enum class PrivateChoice {
    DEFAULT, ALLOW, DENY;
    fun resolve(default: Boolean): Boolean = when (this) {
        DEFAULT -> default
        ALLOW -> true
        DENY -> false
    }
}

data class ManagedExtension(
    val item: PrivateExtension, private val controls: String, val origin: String,
    val required: Set<String>, val optional: Set<String>, val active: Set<String>,
    private val hostPatterns: Set<String>, private val scriptPatterns: Set<String>, val withheld: Set<String>,
    val optionalHosts: Set<String>, val requiredHosts: Set<String>,
    val privateChoice: PrivateChoice, val description: String, val homepage: String, val author: String,
    val userScripts: Boolean?, val fileAccess: Boolean?, val siteAccess: HostAccess?,
    val grantedSites: Set<String>, val source: String, val stopped: String, val warning: String,
) {
    val enabled get() = item.enabled
    val canManage get() = enabled && 'p' in controls
    val canReload get() = stopped == "terminated" && 'p' in controls
    private fun effective(patterns: Set<String>) = if (fileAccess == false)
        patterns.filterNot { it.startsWith("file:") }.toSet() else patterns
    val hosts get() = effective(hostPatterns)
    val scripts get() = effective(scriptPatterns)
    val restrictedFiles get() = if (fileAccess == false)
        (hostPatterns + scriptPatterns).filter { it.startsWith("file:") }.toSet() else emptySet()
    val effectiveApis get() = if (userScripts == false) active - "userScripts" else active
    val canChange get() = if (enabled) 'd' in controls else 'e' in controls
    val hasOptions get() = 'o' in controls
    val canRemove get() = 'r' in controls
    val canAllowPrivate get() = 'p' in controls && item.canChange
    val grantedOptional get() = optional.intersect(active)
    val ungrantedOptional get() = optional - active
}
