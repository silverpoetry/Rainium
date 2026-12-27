package silverpoetry.rainium.browser

/**
 * Reordering uses the positions at pickup, never the positions of neighbours in flight.
 * Once the smaller footprint is inside the larger one, the occupied row yields.
 * This works in either direction, even if the group spans multiple screens.
 * Moving back across a small dead band reverses the preview.
 * This only selects the insertion position. It never limits the pointer's movement.
 */
class HomeDragTargets(source: Int, tops: IntArray, heights: IntArray, step: Int) {
    private val initial: Int
    private val thresholds: FloatArray
    private val hysteresis = step / 3f
    var rank: Int
        private set

    init {
        require(source in tops.indices && tops.size == heights.size && step > 0)
        val others = tops.indices.filter { it != source }.sortedBy { tops[it] }
        initial = others.count { tops[it] < tops[source] }
        rank = initial
        thresholds = FloatArray(others.size) { i ->
            val item = others[i]
            val difference = kotlin.math.abs(heights[source] - heights[item]) * .5f
            val reach = if (i < initial) difference else -difference
            tops[item] + heights[item] * .5f + reach
        }
    }

    fun move(center: Float): Int {
        while (rank < thresholds.size && center >= thresholds[rank] + (if (rank < initial) hysteresis else 0f)) rank++
        while (rank > 0 && center <= thresholds[rank - 1] - (if (rank > initial) hysteresis else 0f)) rank--
        return rank
    }
}
