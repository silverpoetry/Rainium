package silverpoetry.rainium.feature.search

import kotlin.math.roundToInt

/** Track finger motion in window coordinates, and item displacement in scroll content coordinates. */
internal data class ReorderDrag(
    val from: Int,
    val last: Int,
    val pitch: Int,
    private val initialCenter: Float,
    private val startScroll: Int,
    private val delta: Float = 0f,
) {
    fun move(dy: Float) = copy(delta = delta + dy)

    private fun displacement(scroll: Int) = (delta + (scroll - startScroll))
        .coerceIn(-from * pitch.toFloat(), (last - from) * pitch.toFloat())

    fun target(scroll: Int) = from + (displacement(scroll) / pitch).roundToInt()

    fun translation(index: Int, scroll: Int): Float {
        val to = target(scroll)
        return when {
            index == from -> displacement(scroll)
            index in (from + 1)..to -> -pitch.toFloat()
            index in to until from -> pitch.toFloat()
            else -> 0f
        }
    }

    fun scrollFactor(viewport: ClosedFloatingPointRange<Float>, edge: Float): Float {
        val y = initialCenter + delta
        val top = viewport.start + edge
        val bottom = viewport.endInclusive - edge
        if (top >= bottom) return 0f
        return ((y - y.coerceIn(top, bottom)) / edge).coerceIn(-1f, 1f)
    }
}
