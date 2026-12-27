package silverpoetry.rainium.window

/** Two separable box passes. Edges repeat the last pixel so a light wallpaper
 * never acquires a dark seam at the status bar. Each pass transposes the result. */
internal fun softenPixels(pixels: IntArray, width: Int, height: Int, radius: Int) {
    require(width in 1..336 && height in 1..336 && pixels.size == width * height && radius in 1..32)
    val line = IntArray(pixels.size)
    val count = 2 * radius + 1
    val half = count / 2
    fun transpose(input: IntArray, output: IntArray, columns: Int, rows: Int) {
        for (row in 0 until rows) {
            val start = row * columns
            var a = half
            var r = half
            var g = half
            var b = half
            for (p in -radius..radius) {
                val value = input[start + p.coerceIn(0, columns - 1)]
                a += value ushr 24
                r += value ushr 16 and 255
                g += value ushr 8 and 255
                b += value and 255
            }
            for (x in 0 until columns) {
                output[x * rows + row] = (a / count shl 24) or (r / count shl 16) or (g / count shl 8) or (b / count)
                val add = input[start + (x + radius + 1).coerceAtMost(columns - 1)]
                val drop = input[start + (x - radius).coerceAtLeast(0)]
                a += (add ushr 24) - (drop ushr 24)
                r += (add ushr 16 and 255) - (drop ushr 16 and 255)
                g += (add ushr 8 and 255) - (drop ushr 8 and 255)
                b += (add and 255) - (drop and 255)
            }
        }
    }
    repeat(2) {
        transpose(pixels, line, width, height)
        transpose(line, pixels, height, width)
    }
}
