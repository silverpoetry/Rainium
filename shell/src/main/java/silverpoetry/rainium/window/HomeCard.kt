package silverpoetry.rainium.window

import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import silverpoetry.rainium.browser.BrowsingMode
import silverpoetry.rainium.browser.TabInfo
import silverpoetry.rainium.browser.WindowState

/** Lift first, steer towards the grid afterwards. Keep the original aspect
 * during the initial pull, then crop to the preview's TopCenter framing. */
internal fun interpolateBounds(start: Rect, end: Rect, progress: Float): Rect {
    val p = progress.coerceIn(0f, 1f)
    if (p == 0f || start.isEmpty) return start
    if (p == 1f) return end
    val steer = p * p * (2f - p)
    val width = start.width + (end.width - start.width) * p
    val center = start.center.x + (end.center.x - start.center.x) * steer
    val y = start.top + (end.top - start.top) * steer + start.height * .18f * p * (1f - p)
    val linear = start.height + (end.height - start.height) * p
    val full = maxOf(linear, start.height * width / start.width)
    val t = ((p - .18f) / .64f).coerceIn(0f, 1f)
    val height = full + (linear - full) * t * t * (3f - 2f * t)
    return Rect(center - width * .5f, y, center + width * .5f, y + height)
}

internal fun cornerProgress(p: Float): Float = 1f - (1f - p) * (1f - p) * (1f - p)

/** Only the selected, local, regular home can be the moving preview. Web
 * surfaces stay at native size. Private cards never contain live content. */
internal class HomeCard(val owner: TabInfo, val preview: Rect) {
    fun matches(state: WindowState) =
        owner.mode == BrowsingMode.REGULAR && state.selected == owner && state.home

    // The grid crops its screenshot to TopCenter. At the opposite end the
    // entire window, including the status and gesture areas, must be identity.
    fun frame(window: Rect, viewport: Rect, progress: Float): HomeFrame {
        val p = progress.coerceIn(0f, 1f)
        val crop = lerp(window, viewport, p)
        val clip = interpolateBounds(window, preview, p)
        val scale = maxOf(clip.width / crop.width, clip.height / crop.height)
        return HomeFrame(clip, scale, clip.center.x - crop.center.x * scale, clip.top - crop.top * scale)
    }
}

internal data class HomeFrame(val clip: Rect, val scale: Float, val x: Float, val y: Float)

/** Keep the real wallpaper, clock and dock in one display list above the grid.
 * Only transform the draw pass, so layout, insets and glass coordinates stay put. */
internal fun Modifier.movingHome(card: HomeCard?, progress: State<Float>, previews: TabPreviews): Modifier {
    if (card == null) return this
    return zIndex(1f).blockMovingTouches(true).drawWithCache {
        val path = Path()
        val window = Rect(Offset.Zero, size)
        val radius = 14.dp.toPx()
        onDrawWithContent {
            val p = progress.value.coerceIn(0f, 1f)
            val viewport = previews.viewport
            if (p == 0f || viewport.isEmpty || window.isEmpty) {
                drawContent()
            } else {
                val frame = card.frame(window, viewport, p)
                path.reset()
                path.addRoundRect(RoundRect(frame.clip, CornerRadius(radius * cornerProgress(p))))
                withTransform({
                    clipPath(path)
                    translate(frame.x, frame.y)
                    scale(frame.scale, frame.scale, Offset.Zero)
                }) { this@onDrawWithContent.drawContent() }
            }
        }
    }.graphicsLayer {
        // Cache the unchanged live home during zoom. Scaling every blur and
        // wallpaper path on each frame stalls the first gesture on a cold GPU.
        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
    }
}
