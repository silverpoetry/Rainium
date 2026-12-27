package silverpoetry.rainium.browser

/** Resolves a solid edge on a document appearance change without reading the framebuffer. */
object ViewportEdgeColor {
    private const val OPAQUE = -0x1000000

    /** [page] is the opaque document canvas. [background] is straight ARGB from a visible
     * fixed or sticky container. The engine excludes overlays and ambiguous backgrounds.
     */
    @JvmStatic
    fun resolve(page: Int, background: Int, attached: Boolean): Int {
        val alpha = background ushr 24
        if (!attached || alpha == 0) return page
        // WebKit's PageColorSampler::finishedFixedContainerColor promotes ordinary
        // backgrounds at 75% opacity. Lower alphas blend over the document canvas.
        if (alpha >= 192) return background or OPAQUE

        fun channel(shift: Int): Int {
            val base = (page ushr shift) and 255
            val tint = (background ushr shift) and 255
            return (base * (255 - alpha) + tint * alpha) / 255
        }
        return OPAQUE or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }
}
