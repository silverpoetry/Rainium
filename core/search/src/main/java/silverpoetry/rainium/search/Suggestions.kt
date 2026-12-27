package silverpoetry.rainium.search

fun interface SuggestionSource {
    suspend fun suggest(query: String): List<String>
}

/** Only short, plain search phrases qualify. Never send address syntax or shared input. */
fun suggestionQuery(input: String, enabled: Boolean, regular: Boolean, shared: Boolean,
    composing: Boolean, selection: Boolean): String? {
    if (!enabled || !regular || shared || composing || selection || input.length !in 2..80) return null
    val term = input.trim()
    if (term.length < 2 || term.none(Char::isLetter) || term.equals("localhost", true)) return null
    if (term.any { !it.isLetterOrDigit() && it != ' ' }) return null
    return term
}
