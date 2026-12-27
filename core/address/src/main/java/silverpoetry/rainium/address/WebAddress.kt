package silverpoetry.rainium.address

import java.net.IDN
import java.net.URI
import java.util.Locale

/** Parse locally, never resolve DNS. Keep URI escaping intact, including signed paths. */
class WebAddress private constructor(
    val value: String,
    val scheme: String,
    val host: String,
    val port: Int,
) {
    val secure get() = scheme == "https"
    val origin get() = "$scheme://$host:$port"
    val authority get() = if (port == defaultPort(scheme)) host else "$host:$port"
    val loopback get() = host.trimEnd('.') == "localhost" || host.endsWith(".localhost") ||
        (host.startsWith("127.") && host.count { it == '.' } == 3 && host.all { it.isDigit() || it == '.' }) ||
        host == "[::1]" || host == "[0:0:0:0:0:0:0:1]"

    /** Only for deciding when to present the Android local-network permission rationale.
     * Actual access is enforced by Android after address resolution. */
    val localNetwork: Boolean get() {
        if (loopback) return false
        val name = host.trimEnd('.')
        if (name.startsWith('[')) {
            val literal = name.removeSurrounding("[", "]")
            if (literal.startsWith("::ffff:") && '.' in literal) return localV4(literal.substringAfterLast(':'))
            val leading = literal.substringBefore(':').toIntOrNull(16) ?: return false
            return leading in 0xfc00..0xfdff || leading in 0xfe80..0xfebf
        }
        if (name.all { it.isDigit() || it == '.' }) return localV4(name)
        return '.' !in name || localDomains.any { name.endsWith(it) }
    }

    override fun toString() = "WebAddress($scheme)"

    companion object {
        private val delimiters = charArrayOf('/', '?', '#')
        private val localDomains = listOf(".local", ".lan", ".home", ".internal", ".home.arpa")
        private val hexNumber = Regex("0[xX][a-fA-F0-9]+")
        private fun defaultPort(scheme: String) = if (scheme == "http") 80 else 443
        private fun localV4(text: String): Boolean {
            val octets = text.split('.').map { it.toIntOrNull() ?: return false }
            if (octets.size != 4) return false
            val (a, b) = octets
            return a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168) ||
                (a == 169 && b == 254) || (a == 100 && b in 64..127)
        }

        /** Requires a complete scheme. Only the address editor may infer HTTPS. */
        @JvmStatic
        fun parse(raw: String): WebAddress? {
            if (raw.length !in 8..8192 || '\\' in raw || raw.any { it.isISOControl() }) return null
            val scheme = when {
                raw.startsWith("https://", true) -> "https"
                raw.startsWith("http://", true) -> "http"
                else -> return null
            }
            val start = scheme.length + 3
            val end = raw.indexOfAny(delimiters, start).let { if (it < 0) raw.length else it }
            val authority = raw.substring(start, end)
            if (authority.isEmpty() || authority.length > 1024 || authority.endsWith(':') ||
                authority.any { it == '@' || it == '%' || it.isWhitespace() || it.category == CharCategory.FORMAT }) return null
            val literal = authority.startsWith('[')
            val split = if (literal) authority.indexOf(']') + 1 else authority.indexOf(':').let {
                if (it < 0) authority.length else it
            }
            if (split <= 0) return null
            val suffix = authority.substring(split)
            val port = if (suffix.isEmpty()) defaultPort(scheme) else {
                if (!suffix.startsWith(':') || suffix.drop(1).any { it !in '0'..'9' }) return null
                suffix.drop(1).toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            }
            return try {
                val source = authority.substring(0, split)
                val host = if (literal) source.lowercase(Locale.ROOT) else {
                    val ascii = IDN.toASCII(source, IDN.USE_STD3_ASCII_RULES).lowercase(Locale.ROOT)
                    if (ascii.isEmpty() || ascii.length > 254 || ascii.startsWith('.') || ".." in ascii) return null
                    // Reject shortened, octal and hex addresses. Chromium and platform URI APIs
                    // disagree about their interpretation (including origins and loopback scope).
                    val last = ascii.trimEnd('.').substringAfterLast('.')
                    if (last.all { it in '0'..'9' } || hexNumber.matches(last)) {
                        val parts = ascii.split('.')
                        if (parts.size != 4 || parts.any { it.toIntOrNull() !in 0..255 || it != it.toInt().toString() }) return null
                    }
                    ascii
                }
                val address = URI.create("$scheme://$host$suffix" + raw.substring(end))
                if (address.host == null || address.rawUserInfo != null || address.rawAuthority != host + suffix) return null
                val value = address.toASCIIString()
                if (value.length > 8192) null else WebAddress(value, scheme, host, port)
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }
}
