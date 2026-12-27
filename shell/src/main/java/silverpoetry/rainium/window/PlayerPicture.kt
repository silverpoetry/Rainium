package silverpoetry.rainium.window

import android.content.Context
import android.graphics.Matrix
import android.view.TextureView
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntRect
import kotlin.math.roundToInt

internal enum class PictureMode(val title: String) {
    FIT("适应"), CROP("铺满"), ORIGINAL("原始大小");

    fun next() = entries[(ordinal + 1) % entries.size]
}

internal data class Picture(val width: Int, val height: Int, val mode: PictureMode) {
    fun viewport(w: Int, h: Int): Pair<Int, Int> {
        if (mode == PictureMode.CROP || w == 0 || h == 0) return w to h
        val fit = minOf(w.toDouble() / width, h.toDouble() / height)
        val factor = if (mode == PictureMode.ORIGINAL) minOf(1.0, fit) else fit
        return (width * factor).roundToInt().coerceIn(1, w) to (height * factor).roundToInt().coerceIn(1, h)
    }

    /** Bounds of the visible video in window pixels, without the outside bars. */
    fun sourceRect(box: IntRect): IntRect? {
        if (box.isEmpty || width <= 0 || height <= 0) return null
        val (w, h) = viewport(box.width, box.height)
        val x = box.left + (box.width - w + 1) / 2
        val y = box.top + (box.height - h + 1) / 2
        return IntRect(x, y, x + w, y + h)
    }

    fun cropScale(w: Int, h: Int): Pair<Float, Float> {
        if (mode != PictureMode.CROP || w == 0 || h == 0) return 1f to 1f
        val ratio = (width.toDouble() * h / (height.toDouble() * w)).toFloat()
        return maxOf(1f, ratio) to maxOf(1f, 1f / ratio)
    }
}

internal fun Modifier.pictureBounds(picture: Picture) = layout { child, bounds ->
    val (w, h) = picture.viewport(bounds.maxWidth, bounds.maxHeight)
    val content = child.measure(Constraints.fixed(w, h))
    layout(w, h) { content.place(0, 0) }
}

// Keep a single decoder output even when changing scale on a paused frame.
internal class PictureView(context: Context) : TextureView(context) {
    var picture: Picture? = null
        set(value) {
            if (value == field) return
            field = value
            transformPicture()
        }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        transformPicture()
    }

    private fun transformPicture() {
        val (x, y) = picture?.cropScale(width, height) ?: return
        setTransform(Matrix().apply { setScale(x, y, width / 2f, height / 2f) })
    }
}
