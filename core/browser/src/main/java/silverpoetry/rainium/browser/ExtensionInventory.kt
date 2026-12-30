package silverpoetry.rainium.browser

/** A registry snapshot. Grants and extension metadata never enter a backup or a navigation argument. */
data class ExtensionInventory(val privateEnabled: Boolean, val items: List<ManagedExtension>) {
    companion object {
        private const val WIDTH = 16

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
                ManagedExtension(item, record[2], record[3], values(4), values(5), values(6),
                    values(7), values(8), values(9), values(10), values(11), choice, record[13], record[14], record[15])
            }
            if (items.map { it.item.id }.toSet() != byId.keys || items.size != byId.size) return null
            return ExtensionInventory(enabled, items.sortedBy { it.item.name.lowercase() })
        }
    }
}

enum class ExtensionChange { ENABLE, DISABLE, REMOVE, INHERIT, OPTIONS }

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
    val hosts: Set<String>, val scripts: Set<String>, val withheld: Set<String>,
    val optionalHosts: Set<String>, val requiredHosts: Set<String>,
    val privateChoice: PrivateChoice, val description: String, val homepage: String, val author: String,
) {
    val enabled get() = item.enabled
    val canChange get() = if (enabled) 'd' in controls else 'e' in controls
    val hasOptions get() = 'o' in controls
    val canRemove get() = 'r' in controls
    val canAllowPrivate get() = 'p' in controls && item.canChange
    val grantedOptional get() = optional.intersect(active)
    val ungrantedOptional get() = optional - active
}
