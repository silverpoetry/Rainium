package silverpoetry.rainium.window

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.player.PlayerFrame

internal fun timelinePosition(position: Int, duration: Int, drag: Float?, preview: SeekPreview?): Float =
    (preview?.target?.toFloat() ?: drag ?: position.toFloat()).coerceIn(0f, duration.coerceAtLeast(0).toFloat())

internal fun progressX(time: Float, duration: Int, width: Float, rtl: Boolean): Float {
    val progress = if (duration > 0 && time.isFinite()) (time / duration).coerceIn(0f, 1f) else 0f
    return width * if (rtl) 1f - progress else progress
}

/** Material handles gestures, keyboard controls and accessibility. One draw pass
 * places both lines and the marker in exactly the same coordinate system. */
@Composable
internal fun PlayerTimeline(frame: PlayerFrame, current: Float, dragging: Boolean, modifier: Modifier,
    change: (Float) -> Unit, finish: () -> Unit) {
    val duration = frame.duration
    val position = current.coerceIn(0f, duration.toFloat())
    val slider = remember(duration) { SliderState(position, 0, 0f..duration.toFloat()) }
    slider.value = position
    Slider(state = slider, onValueChange = change, onValueChangeFinished = finish,
        modifier = modifier.heightIn(min = 48.dp).semantics { contentDescription = "播放进度" },
        // Reserve the largest marker at both ends even before pressing down.
        thumb = { Spacer(Modifier.size(20.dp)) },
        track = { PlaybackTrack(position, duration, frame.buffered, dragging) })
}

@Composable
internal fun PlaybackTrack(position: Float, duration: Int, bufferedMs: Int, dragging: Boolean) {
    Canvas(Modifier.fillMaxWidth().height(20.dp)) {
        val rtl = layoutDirection == LayoutDirection.Rtl
        val start = Offset(if (rtl) size.width else 0f, center.y)
        val playhead = Offset(progressX(position, duration, size.width, rtl), center.y)
        val buffered = Offset(progressX(bufferedMs.toFloat(), duration, size.width, rtl), center.y)
        val stroke = (if (dragging) 5.dp else 3.dp).toPx()
        fun segment(end: Offset, alpha: Float) {
            if (end != start) drawLine(Color.White.copy(alpha), start, end, stroke, StrokeCap.Round)
        }
        segment(Offset(size.width - start.x, center.y), .24f)
        segment(buffered, .42f)
        segment(playhead, 1f)
        drawCircle(Color.White, (if (dragging) 9.dp else 6.dp).toPx(), playhead)
    }
}
