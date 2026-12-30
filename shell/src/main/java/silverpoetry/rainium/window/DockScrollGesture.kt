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

/** A root offset can come from an inner scroller promoted after page load.
 * Confirm the live scroll owner once on the first advance of a drag. Keep
 * finger travel while waiting and always allow a downward reveal. */
internal class RootScrollTravel(
    private val confirm: ((Boolean) -> Unit) -> Unit,
    private val advance: (Float) -> Unit,
) {
    private var last = Float.NaN
    private var pending = 0f
    private var gesture = 0L
    private enum class Phase { IDLE, WAITING_FOR_SCROLL, CHECKING, ALLOWED, BLOCKED }
    private var phase = Phase.IDLE

    fun begin() {
        gesture++
        pending = 0f
        phase = Phase.WAITING_FOR_SCROLL
    }

    fun end() {
        phase = Phase.IDLE
        pending = 0f
    }

    fun offset(y: Float, user: Boolean) {
        if (!y.isFinite()) return
        val advanced = user && y > last
        last = y
        if (!advanced || phase != Phase.WAITING_FOR_SCROLL) return
        phase = Phase.CHECKING
        val request = gesture
        confirm { allowed ->
            if (request == gesture && phase == Phase.CHECKING) {
                phase = if (allowed) Phase.ALLOWED else Phase.BLOCKED
                val distance = pending
                pending = 0f
                if (allowed && distance > 0f) advance(distance)
            }
        }
    }

    fun consume(delta: Float): Float {
        if (phase == Phase.IDLE) return 0f
        if (delta <= 0f || phase == Phase.ALLOWED) {
            pending = 0f
            return delta
        }
        if (phase != Phase.BLOCKED) pending += delta
        return 0f
    }
}
