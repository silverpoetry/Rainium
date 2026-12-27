package silverpoetry.rainium.window

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

/** The preview is a cropped window, not a scaled replica of the device screen. */
internal data class TabGridSize(val columns: Int, val previewRatio: Float) {
    companion object {
        const val edge = 14
        const val spacing = 12
        const val inset = 6
        const val heading = 48

        /** All inputs are dp except for the source aspect ratio. Leave two rows
         * above the add button on short screens, subject to a useful minimum height. */
        fun fit(width: Float, height: Float, pageRatio: Float): TabGridSize {
            val columns = when {
                width < 308f -> 1
                width < 576f -> 2
                else -> ((width - edge * 2 + spacing) / 185f).toInt().coerceIn(3, 6)
            }
            val previewWidth = ((width - edge * 2 - spacing * (columns - 1)) / columns - inset * 2)
                .coerceAtLeast(1f)
            val limit = ((height - 110f - edge * 2) * .5f - heading - inset).coerceIn(92f, 224f)
            val ratio = max(max(.94f, previewWidth / limit), pageRatio.coerceIn(0f, 1.8f))
            return TabGridSize(columns, ratio)
        }
    }
}

/** Gesture decision in physical pixels, independent of RTL and a tab's index. */
internal object TabDismissPolicy {
    fun horizontal(dx: Float, dy: Float, slop: Float) = abs(dx) > slop && abs(dx) > 1.35f * abs(dy)

    fun threshold(width: Float, density: Float) = min(width * .36f, 116f * density)

    fun commit(dx: Float, velocityX: Float, velocityY: Float, width: Float, density: Float): Boolean {
        if (width <= 0f || density <= 0f || dx == 0f) return false
        val quick = abs(velocityX) >= 760f * density && abs(velocityX) > 1.35f * abs(velocityY)
        if (quick && sign(dx) != sign(velocityX)) return false
        if (abs(dx) >= threshold(width, density)) return true
        return quick && abs(dx) >= min(width * .18f, 32f * density)
    }
}
