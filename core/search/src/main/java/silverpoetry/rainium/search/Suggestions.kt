package silverpoetry.rainium.search

/** Never send a custom engine's input to another provider. */
enum class SuggestionProvider(val endpoint: String) {
    BING("https://api.bing.com/osjson.aspx?query="),
    BAIDU("https://www.baidu.com/sugrec?prod=pc&wd="),
    GOOGLE("https://suggestqueries.google.com/complete/search?client=firefox&ie=utf-8&oe=utf-8&q=");

    companion object {
        fun forEngine(engine: Engine?): SuggestionProvider? = when (engine?.id) {
            "bing" -> BING
            "baidu" -> BAIDU
            "google" -> GOOGLE
            else -> null
        }
    }
}

fun suggestionRows(term: String, candidates: Sequence<String>): List<String> = candidates
    .map(String::trim)
    .filter { row -> row.length in 1..160 && !row.equals(term, ignoreCase = true) &&
        row.none { it.isISOControl() || it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069' } }
    .distinctBy { it.lowercase() }
    .take(6).toList()

/** Only short, plain search phrases qualify. Never send address syntax or shared input. */
fun suggestionQuery(input: String, enabled: Boolean, regular: Boolean, shared: Boolean,
    composing: Boolean, selection: Boolean): String? {
    if (!enabled || !regular || shared || composing || selection || input.length !in 1..80) return null
    val term = input.trim()
    if (term.length == 1 && term.first().code < 0x80) return null
    if (term.none(Char::isLetter) || term.equals("localhost", true)) return null
    if (term.any { !it.isLetterOrDigit() && it != ' ' }) return null
    return term
}
