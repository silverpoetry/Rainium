package silverpoetry.rainium.browser

/** Android builds advance independently of Chromium. For a local build, keep BASE at
 * the last published tag so the next public release is still offered. */
object RainiumRelease {
    const val BASE = "v0.1.0-preview.18"
    const val SUFFIX = "+1"
    const val ANDROID_CODE = 815411318
    const val DISPLAY = BASE + SUFFIX
    const val PAGE = "https://github.com/silverpoetry/Rainium/releases"
    const val API = "https://api.github.com/repos/silverpoetry/Rainium/releases?per_page=20"
    private val format = Regex("""v(0|[1-9][0-9]{0,7})\.(0|[1-9][0-9]{0,7})\.(0|[1-9][0-9]{0,7})(?:-preview\.([1-9][0-9]{0,7}))?""")

    private fun parts(tag: String): List<Int>? = format.matchEntire(tag)?.groupValues?.let {
        listOf(it[1].toInt(), it[2].toInt(), it[3].toInt(), it[4].toIntOrNull() ?: Int.MAX_VALUE)
    }

    fun newer(tag: String, than: String = BASE): Boolean {
        val a = parts(tag) ?: return false
        val b = parts(than) ?: return false
        for (i in a.indices) if (a[i] != b[i]) return a[i] > b[i]
        return false
    }

    fun page(tag: String): String {
        require(parts(tag) != null)
        return "$PAGE/tag/$tag"
    }

    fun due(now: Long, checked: Long, succeeded: Boolean): Boolean =
        checked <= 0L || now < checked || now - checked >= (if (succeeded) 24 else 1) * 3_600_000L
}
