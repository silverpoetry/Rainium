package silverpoetry.rainium.browser

import silverpoetry.rainium.address.WebAddress

/** User navigation, secure auxiliary operations and local test fixtures have distinct policies. */
enum class NavigationPolicy {
    OFFLINE, LOOPBACK, HTTPS, WEB;

    val online get() = this == WEB || this == HTTPS

    fun accepts(address: String): Boolean = resolve(address) != null

    fun resolve(address: String): WebAddress? {
        if (this == OFFLINE) return null
        val parsed = WebAddress.parse(address) ?: return null
        return when (this) {
            OFFLINE -> null
            HTTPS -> parsed.takeIf { it.secure }
            WEB -> parsed
            LOOPBACK -> parsed.takeIf {
                it.scheme == "http" && it.host == "127.0.0.1" && it.port in 1024..65535 &&
                    address.startsWith("http://127.0.0.1:" + it.port)
            }
        }
    }
}
