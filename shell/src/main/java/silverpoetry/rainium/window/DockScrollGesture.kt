package silverpoetry.rainium.window

import kotlin.math.abs

/** Measure travel in screen dp. Moving the web viewport must not move this origin.
 * Once the axis is locked, even a small reversal immediately unwinds the same drag. */
internal class DockScrollGesture {
    private var startX = 0f
    private var lastY = Float.NaN
    private var vertical = false

    fun begin(x: Float, y: Float) {
        startX = x
        lastY = y
        vertical = false
    }

    fun cancel() { lastY = Float.NaN }

    /** Positive travel collapses the bar. A null result leaves an in-flight settle alone. */
    fun move(x: Float, y: Float): Float? {
        if (!lastY.isFinite() || !x.isFinite() || !y.isFinite()) return null
        var distance = lastY - y
        if (!vertical) {
            val horizontal = abs(x - startX)
            if (horizontal >= SLOP && horizontal > abs(distance)) {
                cancel()
                return null
            }
            if (abs(distance) <= SLOP || abs(distance) < horizontal * 1.25f) return null
            vertical = true
            distance += if (distance > 0) -SLOP else SLOP
        }
        lastY = y
        return distance
    }

    companion object {
        private const val SLOP = 8f
        private const val TRAVEL = 76f

        fun advance(progress: Float, delta: Float) = (progress + delta / TRAVEL).coerceIn(0f, 1f)

        fun settle(progress: Float, velocity: Float): Boolean = when {
            progress <= 0f -> false
            progress >= 1f -> true
            velocity > 320f -> true
            velocity < -320f -> false
            else -> progress >= .5f
        }
    }
}

/** A pointer can cross a dialog, carousel or inner scroller without moving the
 * page. Keep the unconsumed distance until Chromium confirms root travel.
 * A downward drag is always allowed to reveal the toolbar. */
internal class RootScrollTravel {
    private var last = Float.NaN
    private var pending = 0f
    private var tracking = false
    private var moved = false

    fun begin() {
        tracking = true
        pending = 0f
        moved = false
    }

    fun end() {
        tracking = false
        pending = 0f
    }

    fun offset(y: Float, user: Boolean): Float {
        if (!y.isFinite()) return 0f
        val advanced = tracking && user && y > last
        last = y
        if (!advanced) return 0f
        moved = true
        val distance = pending
        pending = 0f
        return distance
    }

    fun consume(delta: Float): Float {
        if (!tracking) return 0f
        if (!moved && delta > 0f) {
            pending += delta
            return 0f
        }
        pending = 0f
        return delta
    }
}
