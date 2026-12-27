package silverpoetry.rainium.window

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.util.lerp

/** Expand the input's clip from the real address cell. Text, caret and IME
 * connection stay at their final size and never move to a second field. */
@Composable
internal fun Modifier.dockExpansion(origin: Rect?, progress: State<Float>, color: Color): Modifier {
    val start = remember { origin }
    var x by remember { mutableFloatStateOf(0f) }
    return onGloballyPositioned { x = it.positionInRoot().x }.drawWithCache {
        val path = Path()
        val corner = CornerRadius(size.height / 2)
        onDrawWithContent {
            val p = progress.value.coerceIn(0f, 1f)
            val left = (start?.left?.minus(x) ?: (size.width * .15f)).coerceIn(0f, size.width)
            val right = (start?.right?.minus(x) ?: (size.width * .85f)).coerceIn(left, size.width)
            val bounds = Rect(lerp(left, 0f, p), 0f, lerp(right, size.width, p), size.height)
            path.rewind()
            path.addRoundRect(RoundRect(bounds, corner))
            clipPath(path) {
                drawRect(color)
                this@onDrawWithContent.drawContent()
            }
        }
    }
}
