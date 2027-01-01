package silverpoetry.rainium.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp

/** The measured bar includes the status inset and any pinned filters. Paint past
 * its lower edge without moving the first row or expanding the touch target. */
@Composable
internal fun ScrollHeader(paper: Color, scrolled: Boolean, content: @Composable () -> Unit) {
    Box {
        HeaderFade(paper, scrolled, Modifier.matchParentSize())
        content()
    }
}

/** Fade the original glyphs into the surface, just as under a pinned category
 * row. A fixed dp falloff keeps the contrast independent of cutouts and title
 * height. The scrim uses one cached brush, with no copy or blur of the list. */
@Composable
internal fun HeaderFade(
    paper: Color, scrolled: Boolean, modifier: Modifier = Modifier.fillMaxWidth(),
    measuredHeight: (() -> Int)? = null,
) {
    val progress = animateFloatAsState(if (scrolled) 1f else 0f, tween(170), label = "title fade")
    Spacer(modifier.layout { measurable, constraints ->
        val title = measuredHeight?.invoke() ?: constraints.maxHeight
        val extent = title + 21.dp.roundToPx()
        val band = measurable.measure(constraints.copy(minHeight = extent, maxHeight = extent))
        layout(band.width, title.coerceIn(constraints.minHeight, constraints.maxHeight)) { band.place(0, 0) }
    }.drawWithCache {
        val fade = Brush.verticalGradient(
            0f to paper, .25f to paper.copy(alpha = .985f), .40f to paper.copy(alpha = .96f),
            .50f to paper.copy(alpha = .91f), .60f to paper.copy(alpha = .86f),
            .66f to paper.copy(alpha = .80f), .72f to paper.copy(alpha = .70f),
            .80f to paper.copy(alpha = .51f), .95f to paper.copy(alpha = .13f),
            1f to paper.copy(alpha = 0f),
            startY = size.height - 100.dp.toPx(), endY = size.height,
        )
        onDrawBehind {
            val alpha = progress.value
            if (alpha > 0f) drawRect(fade, alpha = alpha)
        }
    })
}
