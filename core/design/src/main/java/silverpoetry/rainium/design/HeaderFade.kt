package silverpoetry.rainium.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.material3.MaterialTheme
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import silverpoetry.rainium.design.liquid.liquidSurface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Only a header can supply this layer. In particular selection mode must
// never fall through to a previously sampled website behind the library.
internal val LocalHeaderSource = compositionLocalOf<GlassSource?> { null }

/** Record the visible scene up to the pinned controls. Never include a
 * button, the title or the page behind a sheet in its own reflection. */
@Composable
internal fun rememberHeaderSource(paper: Color, active: Boolean): GlassSource? {
    val source = rememberGlassSource { drawRect(paper) }
    return source.takeIf { active }
}

/** Both materials see exactly the same scene as the space between buttons. */
@Composable
fun Modifier.headerControl(): Modifier {
    val paper = MaterialTheme.colorScheme.surface
    val source = LocalHeaderSource.current ?: return this
    if (LocalLiquidGlass.current) return liquidSurface(source.layer)
    val radius = 6.dp
    return dropShadow(CircleShape, Shadow(radius = 7.dp, color = Color.Black, alpha = .09f))
        .drawBackdrop(
            backdrop = source.layer, shape = { CircleShape },
            effects = { blur(radius.toPx()) },
            onDrawSurface = { drawRect(paper.copy(alpha = .16f)) },
        )
}

/** Record the scroll edge and the list together. Cutting through the edge
 * with a raw-list lens would bring back the glyphs under every action.
 * Only the narrow header strip receives blur. Foreground controls are siblings. */
@Composable
internal fun HeaderBackdrop(
    source: GlassSource?, paper: Color, inset: PaddingValues, content: @Composable (Modifier) -> Unit,
) {
    val body = if (source != null) rememberGlassSource { drawRect(paper) } else null
    Box(Modifier.glassSource(source)) {
        content(Modifier.glassSource(body))
        if (body != null) {
            LiquidEdge(body, paper, Modifier.matchParentSize().layout { measurable, constraints ->
                val height = (inset.calculateTopPadding() + ScrollEdgeFade).roundToPx().coerceAtMost(constraints.maxHeight)
                val band = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                layout(band.width, constraints.maxHeight) { band.place(0, 0) }
            })
        }
    }
}
