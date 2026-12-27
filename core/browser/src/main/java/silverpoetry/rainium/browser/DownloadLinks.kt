package silverpoetry.rainium.browser

import silverpoetry.rainium.address.WebAddress

/** Look up one transfer, never an address by file name. A reused media id must also match its size. */
sealed interface TransferReference {
    class Live(val guid: String) : TransferReference {
        init { require(guid.isNotBlank()) }
    }
    class Saved(val mediaId: Long, val bytes: Long) : TransferReference {
        init { require(mediaId > 0 && bytes >= 0) }
    }
}

/** A temporary result of an explicit menu action. Never stored in a list row or in shared storage. */
class DownloadLinks private constructor(val download: WebAddress?, val page: WebAddress?) {
    override fun toString() = "DownloadLinks"
    companion object {
        @JvmStatic fun resolve(original: String?, redirect: String?, referrer: String?): DownloadLinks? {
            // A redirect can contain a signed token. Prefer the public link the user initially opened.
            // When the source was a blob, internal page or invalid authority, never substitute a redirect.
            val address = original?.takeIf { it.isNotBlank() } ?: redirect.orEmpty()
            val link = WebAddress.parse(address)
            val site = referrer?.let(WebAddress::parse)?.takeIf { it.value != link?.value }
            return if (link == null && site == null) null else DownloadLinks(link, site)
        }

        @JvmStatic fun needsConfirmation(value: WebAddress, mode: BrowsingMode): Boolean =
            mode == BrowsingMode.PRIVATE || value.localNetwork || value.loopback ||
                '?' in value.value || '#' in value.value
    }
}
