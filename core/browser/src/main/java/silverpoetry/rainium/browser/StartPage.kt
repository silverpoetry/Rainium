package silverpoetry.rainium.browser

/** Custom addresses are only targets for explicit regular start commands. */
object StartPage {
    const val KEY = "regular_start_page"
    const val BLANK = "about:blank"
    fun read(value: Any?): String {
        if (value == BLANK) return BLANK
        return (value as? String)?.let { NavigationPolicy.WEB.resolve(it)?.value }.orEmpty()
    }

    fun address(input: String): String? {
        val raw = input.trim()
        if (raw.isEmpty() || raw.any { it.isWhitespace() } || raw.startsWith('/')) return null
        val target = if ("://" in raw) raw else "https://$raw"
        return NavigationPolicy.WEB.resolve(target)?.value
    }
}
