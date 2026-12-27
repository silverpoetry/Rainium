package silverpoetry.rainium.browser

/** Coordinates are relative to the available canvas, excluding the system and browser bars. */
object HomePlacement {
    /**
     * Work in the displayed order, which can differ between a phone and tablet. A free
     * slot only changes the dragged item. Crossing a centre opens a slot by moving
     * precisely the intervening items towards the vacancy. Never push the entire stack.
     */
    fun drop(
        layout: HomeLayout, kind: ToolbarKind, block: HomeBlock, requested: Float,
        blocks: List<HomeBlock>, sizes: IntArray, height: Int, top: Int, gap: Int, step: Int,
        insertion: Int? = null,
    ): HomeLayout {
        require(step > 0 && sizes.size == blocks.size)
        val active = blocks.indexOf(block)
        if (active < 0 || !requested.isFinite() || height <= 0 ||
            sizes.sum() + gap * (blocks.size - 1) > height) return layout
        val anchors = layout.anchors[kind].orEmpty()
        val before = positions(blocks, sizes, height, top, gap, anchors)
        val half = sizes[active] * .5f
        val desired = requested.coerceIn(0f, height.toFloat())
        if (kotlin.math.abs(desired - before[active] - half) < step / 2f) return layout
        val after = before.copyOf()
        val rest = blocks.indices.filter { it != active }.sortedBy { before[it] }
        val from = rest.count { before[it] < before[active] }
        // A live drag can cross the edge of a shorter widget before its centre
        // is reachable. Keyboard moves use the ordinary centre-based order.
        val to = insertion?.takeIf { it in 0..rest.size }
            ?: rest.count { desired > before[it] + sizes[it] / 2f }

        // The items outside this span do not move, even in a short split window.
        val first = minOf(from, to)
        val last = maxOf(from, to)
        var low = rest.getOrNull(first - 1)?.let { before[it] + sizes[it] + gap } ?: 0
        var high = (rest.getOrNull(last)?.let { before[it] - gap } ?: height) - sizes[active]
        if (to > from) for (j in from until to) low += sizes[rest[j]] + gap
        if (to < from) for (j in to until from) high -= sizes[rest[j]] + gap
        // All points in this row must produce the same result. Using unsnapped finger
        // coordinates here makes placement depend on which MOVE event crossed the row.
        val snapped = Math.round((desired - half) / step) * step
        val freeStart = rest.getOrNull(to - 1)?.let { before[it] + sizes[it] + gap } ?: 0
        val freeEnd = (rest.getOrNull(to)?.let { before[it] - gap } ?: height) - sizes[active]
        if (low > high) return layout
        // At a packed edge these two coordinates collapse to the same legal stop.
        // Leave the original gap intact whenever that is possible. If the stack
        // is taller than the remaining space, move it only by the actual deficit.
        val near = freeStart.coerceIn(low, high)
        val far = freeEnd.coerceIn(low, high)
        if (near <= far && snapped > near - step && snapped < far + step) {
            low = near
            high = far
        }
        // At a packed boundary the adjacent edge itself is the last available snap point.
        after[active] = snapped.coerceIn(low, high)
        if (to > from) {
            var edge = after[active]
            for (j in (to - 1) downTo from) {
                val i = rest[j]
                after[i] = minOf(before[i], edge - gap - sizes[i])
                edge = after[i]
            }
        } else if (to < from) {
            var edge = after[active] + sizes[active]
            for (j in to until from) {
                val i = rest[j]
                after[i] = maxOf(before[i], edge + gap)
                edge = after[i] + sizes[i]
            }
        }
        if (after.contentEquals(before)) return layout
        // Encode into the original per-device thousandths. Preview the actual decoded
        // anchors, never the unrounded intermediate coordinates. Keep hidden anchors.
        val next = anchors.toMutableMap()
        val tail = if (to < from) rest[from - 1] else active
        val packedBelow = rest.getOrNull(last)?.let { after[tail] + sizes[tail] + gap == before[it] } == true
        fun anchor(i: Int): Int {
            // The persisted decoder floors pixels. Rounding the fraction alone
            // can leave a hidden one-pixel collision that only appears when the
            // previous neighbour moves away. Compare the two decoded positions.
            val center = after[i] + sizes[i] / 2
            val lower = (center * 1000L / height).toInt().coerceIn(0, 1000)
            val upper = (lower + 1).coerceAtMost(1000)
            val down = center - pixel(lower, height)
            val up = pixel(upper, height) - center
            // At a packed boundary even one extra pixel would push the next,
            // untouched row. Round the moved span towards the available space.
            if (packedBelow && after[i] != before[i] && up > 0) return lower
            return if (down == 0 || down < up) lower else upper
        }
        for (i in blocks.indices) if (after[i] != before[i]) next[blocks[i]] = anchor(i)
        val result = positions(blocks, sizes, height, top, gap, next)
        if (blocks.indices.any { kotlin.math.abs(result[it] - after[it]) > height / 1000 + 1 }) {
            // Previously crowded anchors might be exposed when their neighbour moves.
            for (i in blocks.indices) next[blocks[i]] = anchor(i)
        }
        if (positions(blocks, sizes, height, top, gap, next).contentEquals(before)) return layout
        return layout.copy(anchors = layout.anchors + (kind to next))
    }

    private fun pixel(anchor: Int, height: Int): Int = (anchor * height.toLong() / 1000).toInt()

    fun positions(
        blocks: List<HomeBlock>, heights: IntArray, canvas: Int, top: Int, gap: Int,
        anchors: Map<HomeBlock, Int>,
    ): IntArray {
        require(blocks.size == heights.size && gap >= 0 && top >= 0)
        val y = IntArray(blocks.size)
        var cursor = top
        for (i in blocks.indices) {
            val center = anchors[blocks[i]]
            y[i] = if (center == null) cursor else (pixel(center, canvas) - heights[i] / 2)
            cursor += heights[i] + gap
        }
        // Decode both old and newly snapped anchors. Adapt to new measurements after
        // resizing or a font change, without rewriting the saved layout.
        val sorted = blocks.indices.sortedBy { y[it] + heights[it] / 2 }
        cursor = 0
        for (i in sorted) {
            y[i] = maxOf(y[i], cursor)
            cursor = y[i] + heights[i] + gap
        }
        cursor = maxOf(canvas, heights.sum() + gap * (blocks.size - 1))
        for (i in sorted.asReversed()) {
            y[i] = minOf(y[i], cursor - heights[i])
            cursor = y[i] - gap
        }
        return y
    }
}
