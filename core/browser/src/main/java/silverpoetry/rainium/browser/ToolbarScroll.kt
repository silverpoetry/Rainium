package silverpoetry.rainium.browser

/** Root page offset in dp. Only deliberate scrolling may hide navigation. */
class ToolbarScroll {
    var hidden = false
        private set
    private var anchor = 0f

    // The visual viewport can shift by a toolbar height without any finger reversal.
    // Measure intent in screen space, and require the document itself to scroll.
    private var finger = Float.NaN
    private var pivot = Float.NaN

    /** Expanding the compact URL must also reset the gesture latch. */
    fun expand() {
        hidden = false
        end()
    }

    fun begin(y: Float) {
        finger = y
        pivot = y
    }

    fun move(y: Float) {
        if (!finger.isFinite()) return
        finger = y
        pivot = if (hidden) minOf(pivot, y) else maxOf(pivot, y)
    }

    fun end() {
        finger = Float.NaN
        pivot = Float.NaN
    }

    fun update(offset: Float, userScroll: Boolean): Boolean {
        if (!offset.isFinite()) return hidden
        val y = offset.coerceAtLeast(0f)
        if (y <= 1f && (!finger.isFinite() || finger >= pivot)) hidden = false
        if (!userScroll || y <= 1f) {
            anchor = y
        } else if (hidden) {
            anchor = maxOf(anchor, y)
            if (anchor - y >= 20f && finger - pivot >= 20f) {
                pivot = finger
                hidden = false
                anchor = y
            }
        } else {
            anchor = minOf(anchor, y)
            if (y >= 88f && y - anchor >= 48f && pivot - finger >= 32f) {
                pivot = finger
                hidden = true
                anchor = y
            }
        }
        return hidden
    }
}
