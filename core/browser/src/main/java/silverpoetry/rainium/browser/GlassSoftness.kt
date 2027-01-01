package silverpoetry.rainium.browser

/** Int percentages survive process restarts and backup without quantising to the old toggle. */
object GlassSoftness {
    const val KEY = "glass_softness_percent"
    const val DEFAULT = 55
    const val STRONG = 75

    fun read(stored: Map<String, *>): Int =
        (stored[KEY] as? Int)?.coerceIn(0, 100)
            ?: if (stored[BrowserOption.STRONG_GLASS_BLUR.key] == true) STRONG else DEFAULT
}
