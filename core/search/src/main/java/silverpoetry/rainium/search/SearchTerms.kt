package silverpoetry.rainium.search

import java.net.URI
import java.net.URLDecoder

/** A local editor hint only. The actual address remains visible on the browser toolbar. */
class SearchTerms(val engine: Engine, val query: String)

fun SearchCatalog.termsFor(address: String): SearchTerms? {
    if (address.length !in 1..8192 || !address.startsWith("https://", true)) return null
    val uri = try { URI(address) } catch (_: java.net.URISyntaxException) { return null }
    if (uri.rawUserInfo != null || uri.host == null) return null
    // Treat extra parameters as unrelated only on the built-in result endpoints.
    val builtIn = if (uri.port in listOf(-1, 443)) when (uri.host.lowercase()) {
        "www.google.com", "google.com" -> if (uri.rawPath == "/search") "google" to "q" else null
        "www.bing.com", "cn.bing.com", "bing.com" -> if (uri.rawPath == "/search") "bing" to "q" else null
        "www.baidu.com", "m.baidu.com" -> if (uri.rawPath == "/s") "baidu" to "wd" else null
        else -> null
    } else null
    if (builtIn != null) {
        val values = uri.rawQuery.orEmpty().split('&').filter { it.substringBefore('=') == builtIn.second }
        if (values.isNotEmpty()) {
            val value = values.singleOrNull()?.substringAfter('=', "") ?: return null
            return decoded(value)?.let { SearchTerms(engines.first { engine -> engine.id == builtIn.first }, it) }
        }
    }
    // A custom engine can embed its placeholder in a path or a parameter. Only
    // accept an unambiguous exact round-trip, never an arbitrary URL substring.
    return engines.asSequence().filterNot { it.builtIn }.mapNotNull { engine ->
        val prefix = engine.template.substringBefore("%s")
        val suffix = engine.template.substringAfter("%s")
        if (!address.startsWith(prefix) || !address.endsWith(suffix) ||
            address.length <= prefix.length + suffix.length) return@mapNotNull null
        val term = decoded(address.substring(prefix.length, address.length - suffix.length)) ?: return@mapNotNull null
        if (engine.search(term) == address) SearchTerms(engine, term) else null
    }.singleOrNull()
}

private fun decoded(value: String): String? = try {
    URLDecoder.decode(value, "UTF-8").takeIf { text ->
        text.isNotBlank() && text.none { it.isISOControl() || it == '\uFFFD' || Character.getType(it) == Character.FORMAT.toInt() }
    }
} catch (_: IllegalArgumentException) { null }
