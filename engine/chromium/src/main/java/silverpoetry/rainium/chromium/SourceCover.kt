package silverpoetry.rainium.chromium

import kotlin.math.abs

/** Small, document-local cache. Only colors are retained, never website pixels. */
internal class SourceCover {
    private var width = 0
    private var height = 0
    private var base = 0
    private var sampled = false
    private var finalSample = false
    private var color: Int? = null
    private class Read(val settled: Boolean, val callbacks: MutableList<(Int?) -> Unit>)
    private var pending: Read? = null
    private var checkBlank = true

    fun reset() {
        pending = null
        checkBlank = true
        sampled = false
        finalSample = false
        color = null
    }

    /** A second probe is allowed after a late cover image has finished loading. */
    fun resolve(width: Int, height: Int, base: Int, settled: Boolean, read: ((IntArray?) -> Unit) -> Unit, done: (Int?) -> Unit) {
        if (width != this.width || height != this.height || base != this.base) {
            reset()
            this.width = width
            this.height = height
            this.base = base
        }
        if (sampled && (!settled || finalSample)) return done(color)
        // Home handoff and the visible page may ask for the same band. A
        // late reply must not be discarded just because the UI was revealed.
        val active = pending
        if (active != null && (active.settled || !settled)) {
            active.callbacks.add(done)
            return
        }
        val request = Read(settled, mutableListOf(done))
        pending = request
        read { pixels ->
            val result = if (pending !== request) null else {
                pending = null
                accept(pixels, settled)
            }
            request.callbacks.forEach { it(result) }
        }
    }

    private fun accept(pixels: IntArray?, settled: Boolean): Int? {
        // A gesture or surface swap can suppress a read.
        if (pixels == null) return color
        val next = representative(pixels)
        // The layout can already describe a complex header while the
        // compositor still presents its clear color. Confirm a blank band
        // on a later frame before accepting it, including on a white page.
        if (checkBlank && next != null && near(next, -1, 4)) {
            checkBlank = false
            return color
        }
        checkBlank = false
        sampled = true
        finalSample = settled
        color = next ?: base
        return color
    }

    companion object {
        const val WIDTH = 29
        const val HEIGHT = 2

        /** Require both rows to describe a continuous surface across the screen.
         * Dark titles, accent pixels and dividers must not tint a white document. */
        fun representative(pixels: IntArray): Int? {
            if (pixels.size != WIDTH * HEIGHT) return null
            val row = pixels.copyOf(WIDTH)
            var vertical = 0
            var smooth = 0
            for (i in row.indices) {
                val a = row[i]
                val b = pixels[i + WIDTH]
                if (a ushr 24 != 255 || b ushr 24 != 255) return null
                if (near(a, b, 12)) vertical++
                if (i > 0 && near(a, row[i - 1], 18)) smooth++
            }
            if (vertical < 25 || smooth < 23) return null
            fun channel(shift: Int): Int {
                val values = IntArray(WIDTH) { row[it] ushr shift and 255 }
                values.sort()
                return values[WIDTH / 2]
            }
            val color = -0x1000000 or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
            return color.takeIf { near(row.first(), it, 48) && near(row.last(), it, 48) &&
                row.count { point -> near(point, it, 36) } >= 24 }
        }

        private fun near(a: Int, b: Int, delta: Int) =
            abs((a shr 16 and 255) - (b shr 16 and 255)) <= delta &&
                abs((a shr 8 and 255) - (b shr 8 and 255)) <= delta &&
                abs((a and 255) - (b and 255)) <= delta
    }
}
