package silverpoetry.rainium.window

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Animate from the actual decoder state, including external transport events.
 * The triangle's tip flattens into the right stem. Reversal keeps the current path. */
@Composable
internal fun PlayPauseGlyph(paused: Boolean, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    val progress = animateFloatAsState(if (paused) 0f else 1f, tween(210), label = "播放状态")
    val path = remember { Path() }
    Canvas(modifier.size(24.dp).semantics { contentDescription = if (paused) "继续" else "暂停" }) {
        val t = progress.value
        val u = size.minDimension / 24f
        val x = (7f + t) * u
        val y = (4.55f + .45f * t) * u
        val right = (7f + 9f * t) * u
        val tip = (19.5f - 3.5f * t) * u
        val weight = (1.85f + .45f * t) * u
        drawLine(tint, Offset(x, y), Offset(x, 24f * u - y), weight, StrokeCap.Round)
        path.reset()
        path.moveTo(right, y)
        path.lineTo(tip, 12f * u)
        path.lineTo(right, 24f * u - y)
        drawPath(path, tint, style = Stroke(weight, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
internal fun PlaybackGlyph(icon: Int, label: String, tint: Color = LocalContentColor.current) {
    AnimatedContent(icon, Modifier.semantics { contentDescription = label }, transitionSpec = {
        (fadeIn(tween(145)) + scaleIn(tween(180), .78f)) togetherWith
            (fadeOut(tween(95)) + scaleOut(tween(125), .78f))
    }, label = "播放控件") { id ->
        Icon(painterResource(id), null, tint = tint)
    }
}
