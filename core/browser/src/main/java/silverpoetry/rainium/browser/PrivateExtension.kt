package silverpoetry.rainium.browser

/** Transient view of a Chromium grant. This is intentionally not a backed-up preference. */
data class PrivateExtension(val id: String, val name: String, val version: String, val status: Access) {
    enum class Access { ALLOWED, BLOCKED, UNSUPPORTED, DISABLED, DISABLED_ALLOWED, DISABLED_UNSUPPORTED }
    val enabled get() = status != Access.DISABLED && status != Access.DISABLED_ALLOWED &&
        status != Access.DISABLED_UNSUPPORTED
    val supported get() = status != Access.UNSUPPORTED && status != Access.DISABLED_UNSUPPORTED
    val allowed get() = status == Access.ALLOWED || status == Access.DISABLED_ALLOWED
    val canChange get() = allowed || status == Access.BLOCKED

    companion object {
        private val extensionId = Regex("[a-p]{32}")

        /** JNI sends four strings per entry. Never interpret a shifted field as permission. */
        fun decode(rows: List<String>): List<PrivateExtension> {
            if (rows.size % 4 != 0) return emptyList()
            return rows.chunked(4).mapNotNull { (id, name, version, state) ->
                if (!extensionId.matches(id) || version.isBlank() || name.isBlank()) return@mapNotNull null
                val access = Access.entries.firstOrNull { it.name.lowercase() == state } ?: return@mapNotNull null
                PrivateExtension(id, name, version, access)
            }.distinctBy { it.id }.sortedBy { it.name.lowercase() }
        }
    }
}
