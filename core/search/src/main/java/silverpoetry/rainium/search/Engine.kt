package silverpoetry.rainium.search

import java.net.URI
import java.net.URLEncoder
import java.util.UUID

data class Engine(val id: String, val name: String, val template: String) {
    val builtIn get() = id in builtInIds

    init {
        require(builtIn || UUID.fromString(id).toString() == id)
        require(validName(name) && validTemplate(template))
    }

    fun search(text: String) = expand(template, text)

    companion object {
        private val builtInIds = setOf("google", "bing", "baidu")

        fun expand(template: String, text: String): String {
            val query = text.trim()
            require(query.isNotEmpty() && validTemplate(template))
            val encoded = URLEncoder.encode(query, "UTF-8").replace("+", "%20")
            return template.replace("%s", encoded)
        }

        val defaults = listOf(
            Engine("google", "Google", "https://www.google.com/search?q=%s"),
            Engine("bing", "必应", "https://www.bing.com/search?q=%s"),
            Engine("baidu", "百度", "https://www.baidu.com/s?wd=%s"),
        )

        fun validName(value: String) = value.length in 1..48 && value.isNotBlank() &&
            value == value.trim() && value.none { it.isISOControl() }

        fun validTemplate(value: String): Boolean {
            val position = value.indexOf("%s")
            if (value.length > 4096 || position < 0 || position != value.lastIndexOf("%s")) return false
            val url = try {
                URI.create(value.replace("%s", "x"))
            } catch (_: IllegalArgumentException) {
                return false
            }
            if (url.scheme?.lowercase() !in setOf("https", "http") || url.host == null ||
                url.rawUserInfo != null || url.port == 0 || url.port > 65535) return false
            val start = url.scheme.length + 3 + url.rawAuthority.length
            return position >= start && position < value.substringBefore('#').length
        }
    }
}
