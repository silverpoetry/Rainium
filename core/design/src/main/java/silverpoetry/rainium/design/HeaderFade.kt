package silverpoetry.rainium.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.material3.MaterialTheme
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import silverpoetry.rainium.design.liquid.liquidSurface
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp

// Only a header can supply this layer. In particular selection mode must
// never fall through to a previously sampled website behind the library.
internal val LocalHeaderSource = compositionLocalOf<GlassSource?> { null }

/** Record the scrolling body, never its header or the page behind the sheet.
 * Ordinary frost and refraction consume the same unmasked pixels. */
@Composable
internal fun rememberHeaderSource(paper: Color, active: Boolean): GlassSource? {
    val source = rememberGlassSource { drawRect(paper) }
    return source.takeIf { active }
}

/** All pinned actions use a single material policy. The fade underneath is for
 * title contrast only. A lens must never sample that fade or another button. */
@Composable
fun Modifier.headerControl(): Modifier {
    val paper = MaterialTheme.colorScheme.surface
    val source = LocalHeaderSource.current ?: return this
    val radius = if (LocalStrongGlassBlur.current) 16.dp else 9.dp
    if (LocalLiquidGlass.current) return liquidSurface(source.layer, headerBlur = radius)
    return dropShadow(CircleShape, Shadow(radius = 7.dp, color = Color.Black, alpha = .09f))
        .drawBackdrop(
            backdrop = source.layer, shape = { CircleShape },
            effects = { blur(radius.toPx()) },
            onDrawSurface = { drawRect(paper.copy(alpha = .46f)) },
        )
}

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
