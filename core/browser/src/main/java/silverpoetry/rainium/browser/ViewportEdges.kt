package silverpoetry.rainium.browser

/** One main-document reply. Keep the two edges on the same layout revision. */
data class ViewportEdges(
    val top: Int,
    val bottom: Int,
    val fixedBottom: Boolean,
    val separateScroller: Boolean = false,
) {
    companion object {
        private const val SEPARATE_SCROLLER = 16

        fun from(values: IntArray?): ViewportEdges? {
            if (values == null || values.size != 4 || values[0] ushr 24 != 255 || (values[3] and SEPARATE_SCROLLER.inv()) !in 0..11) return null
            val bottom = values[3] and 2 != 0
            return ViewportEdges(
                ViewportEdgeColor.resolve(values[0], values[1], values[3] and 1 != 0),
                ViewportEdgeColor.resolve(values[0], values[2], bottom),
                bottom,
                values[3] and SEPARATE_SCROLLER != 0,
            )
        }
    }
}
