package silverpoetry.rainium.browser

/** Relative to Android's shared Download collection. Never interpret a URL or device path. */
class DownloadFolder private constructor(val child: String) {
    val relative get() = if (child.isEmpty()) "Download/" else "Download/$child/"
    val label get() = if (child.isEmpty()) "Download" else "Download/$child"

    override fun equals(other: Any?) = other is DownloadFolder && child == other.child
    override fun hashCode() = child.hashCode()
    override fun toString() = "DownloadFolder"

    companion object {
        @JvmField val ROOT = DownloadFolder("")
        @JvmStatic fun parse(text: String): DownloadFolder? {
            if (text.isEmpty()) return ROOT
            if (text.length > 180 || text.toByteArray().size > 320) return null
            val parts = text.split('/')
            if (parts.size > 4 || parts.any { part ->
                    part.isBlank() || part != part.trim() || part.startsWith('.') || part.endsWith('.') ||
                        part.toByteArray().size > 128 ||
                        part.any { it in "\\:*?\"<>|" || it.isISOControl() || it.category == CharCategory.FORMAT }
                }) return null
            return DownloadFolder(text)
        }
    }
}
