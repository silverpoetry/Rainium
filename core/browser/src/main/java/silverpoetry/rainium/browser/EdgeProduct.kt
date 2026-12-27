package silverpoetry.rainium.browser

import java.net.URI

/** Only a product selected on the official store can start this channel. Never take a URL from page script. */
class EdgeProduct private constructor(val id: String) {
    val canonicalListingUrl get() = "https://microsoftedge.microsoft.com/addons/detail/$id"
    /** The caller supplies the version of the running engine. */
    fun request(engineVersion: String): URI {
        require(VERSION.matches(engineVersion))
        return URI.create("https://edge.microsoft.com/extensionwebstorebase/v1/crx" +
            "?response=redirect&prodversion=$engineVersion&acceptformat=crx3&x=id%3D$id%26installsource%3Dondemand%26uc")
    }

    override fun toString() = "EdgeProduct"

    companion object {
        private val VERSION = Regex("[0-9]{1,6}([.][0-9]{1,6}){3}")
        private const val DELIVERY = "msedgeextensions.sf.tlu.dl.delivery.mp.microsoft.com"
        private const val LEGACY = "msedgeextensions.f.tlu.dl.delivery.mp.microsoft.com"

        fun fromPage(page: String): EdgeProduct? {
            if (ExtensionCatalog.identify(page) != ExtensionCatalog.EDGE) return null
            return ExtensionCatalog.detailId(page)?.let(::EdgeProduct)
        }

        /** Follow only Microsoft's supported HTTPS endpoints. The legacy HTTP delivery
         * referral is converted locally to its HTTPS counterpart before any connection. */
        fun next(current: URI, location: String): URI? {
            if (location.isBlank() || location.length > 8192 || location.any { it <= ' ' || it == '\\' }) return null
            val uri = try { current.resolve(location) } catch (_: IllegalArgumentException) { return null }
            if (uri.rawUserInfo != null || uri.rawFragment != null || uri.isOpaque ||
                uri.rawPath.isNullOrEmpty() || !uri.rawPath.startsWith('/')) return null
            val host = uri.host?.lowercase() ?: return null
            if (uri.rawAuthority.lowercase() !in setOf(host, "$host:443")) return null
            if (host == "edge.microsoft.com") return uri.takeIf {
                it.scheme == "https" && it.rawPath.startsWith("/extensionwebstorebase/")
            }
            if (host != DELIVERY && host != LEGACY) return null
            if (uri.scheme != "https" && !(uri.scheme == "http" && uri.port == -1)) return null
            val query = uri.rawQuery?.let { "?$it" }.orEmpty()
            return URI.create("https://$DELIVERY" + uri.rawPath + query)
        }
    }
}
