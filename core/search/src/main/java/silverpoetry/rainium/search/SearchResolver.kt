package silverpoetry.rainium.search

import silverpoetry.rainium.address.WebAddress

enum class InputSource(val scope: SearchScope) {
    HOME(SearchScope.HOME), ADDRESS_BAR(SearchScope.GLOBAL), POPUP(SearchScope.GLOBAL)
}

sealed interface Destination {
    data class Web(val url: String) : Destination
    data class Query(val url: String, val engine: Engine) : Destination
    enum class Error : Destination { EMPTY, INVALID_ADDRESS, UNAVAILABLE_ENGINE, TOO_LONG }
}

/** Local classification only. Never resolve a host or submit ambiguous URL data as a query. */
object SearchResolver {
    private val scheme = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")
    private val hostPort = Regex("^[^/:?#\\s]+:[0-9]+(?:[/?#]|$)")
    private val delimiters = charArrayOf('/', '?', '#')

    fun resolve(
        text: String,
        source: InputSource,
        catalog: SearchCatalog,
        overrideId: String? = null,
    ): Destination {
        val input = text.trim()
        if (input.isEmpty()) return Destination.Error.EMPTY
        if (input.length > 8192) return Destination.Error.TOO_LONG
        if (input.any { it.isISOControl() }) return Destination.Error.INVALID_ADDRESS
        val explicit = input.startsWith("http://", true) || input.startsWith("https://", true)
        val protocolRelative = input.startsWith("//")
        val rest = when {
            explicit -> input.substringAfter("://")
            protocolRelative -> input.drop(2)
            else -> input
        }
        val end = rest.indexOfAny(delimiters).let { if (it < 0) rest.length else it }
        val authority = rest.take(end)
        val port = hostPort.containsMatchIn(input)
        if (!explicit && !protocolRelative) {
            if (!port && scheme.containsMatchIn(input)) return Destination.Error.INVALID_ADDRESS
            val looksLikeAddress = authority.startsWith("[") || port ||
                authority.equals("localhost", true) || (input.endsWith("/") && end == input.lastIndex) || '@' in authority || '\\' in input ||
                authority.trimEnd('.', '。').any { it == '.' || it == '。' }
            if (!looksLikeAddress || (authority.any { it.isWhitespace() } && '@' !in authority && !port)) {
                if (input.startsWith('/') || '\\' in input) return Destination.Error.INVALID_ADDRESS
                val engine = if (overrideId == null) catalog.selected(source.scope)
                    else catalog.engines.find { it.id == overrideId } ?: return Destination.Error.UNAVAILABLE_ENGINE
                return Destination.Query(engine.search(input), engine)
            }
        }
        val full = if (explicit) input else "https://$rest"
        val parsed = WebAddress.parse(full.replace(" ", "%20")) ?: return Destination.Error.INVALID_ADDRESS
        return Destination.Web(parsed.value)
    }
}
