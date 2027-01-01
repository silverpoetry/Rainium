package silverpoetry.rainium.browser

/** One-based active match. Zero is also valid when Chromium counted but did not yet select. */
data class FindProgress(val current: Int, val total: Int, val complete: Boolean,
    val markers: List<Float> = emptyList()) {
    init { require(total >= 0 && current in 0..total) }
}

object PageReading {
    const val MANUAL_ZOOM = "manual_zoom_before_system"
    const val MIN_ZOOM = 60
    const val MAX_ZOOM = 220
    fun systemZoom(fontScale: Float): Int = if (fontScale.isFinite() && fontScale > 0f)
        (fontScale * 100 + .5f).toInt().coerceIn(MIN_ZOOM, MAX_ZOOM) else 100

    const val QUERY_LIMIT = 512
    fun accepts(query: String) = query.isNotBlank() && query.length <= QUERY_LIMIT &&
        '\u0000' !in query && !query.last().isHighSurrogate()

    fun truncate(value: String): String {
        val bounded = value.take(QUERY_LIMIT)
        return if (bounded.lastOrNull()?.isHighSurrogate() == true) bounded.dropLast(1) else bounded
    }
}
