package silverpoetry.rainium.design

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect

/** A single contiguous row. Each item takes its own width with it.
 * Snapshot the measured cells, including their internal visual gutters.
 * Never use a translated neighbour's bounds as an insertion threshold. */
internal class RowInsertion(private val cells: Array<Rect>) {
    private val direction = if (cells.first().left <= cells.last().left) 1f else -1f

    fun destination(source: Int, shift: Float, margin: Float): Int {
        val x = shift * direction
        val origin = cells[source]
        val leading = (cells.first().center.x - origin.center.x) * direction - cells.first().width / 2f
        val trailing = (cells.last().center.x - origin.center.x) * direction + cells.last().width / 2f
        // When the large address field is moved to an edge, its centre
        // does not need to reach the original centre of the edge button.
        if (x < leading - margin || x > trailing + margin) return -1
        val step = if (x < 0f) -1 else 1
        var distance = 0f
        var result = source
        while (result + step in cells.indices) {
            val width = cells[result + step].width
            if (kotlin.math.abs(x) < distance + width * .5f) break
            distance += width
            result += step
        }
        return result
    }

    fun move(index: Int, from: Int, to: Int): Offset {
        if (from == to) return Offset.Zero
        val sign = if (from < to) direction else -direction
        val x = when {
            index == from && from < to -> (from+1..to).sumOf { cells[it].width.toDouble() }.toFloat() * sign
            index == from -> (to until from).sumOf { cells[it].width.toDouble() }.toFloat() * sign
            index in minOf(from, to)..maxOf(from, to) -> -cells[from].width * sign
            else -> 0f
        }
        return Offset(x, 0f)
    }

    fun rearrange(destinations: IntArray): List<Offset> {
        val order = IntArray(cells.size)
        destinations.forEachIndexed { index, next -> order[next] = index }
        val offsets = MutableList(cells.size) { Offset.Zero }
        var edge = if (direction > 0) cells.first().left else cells.first().right
        for (index in order) {
            val slot = cells[index]
            offsets[index] = Offset(edge - if (direction > 0) slot.left else slot.right, 0f)
            edge += slot.width * direction
        }
        return offsets
    }
}
