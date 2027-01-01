package silverpoetry.rainium.design

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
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
    return if (active) rememberGlassSource { drawRect(paper) } else null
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

/**
 * Put the page-color fade over the scrolling body and below all fixed controls.
 * Button backdrops capture this composed scene, so glass cannot expose the raw list.
 */
@Composable
internal fun HeaderBackdrop(
    source: GlassSource?,
    paper: Color,
    inset: PaddingValues,
    scrolled: Boolean,
    collapseProgress: (() -> Float)? = null,
    content: @Composable () -> Unit,
) {
    val progress: () -> Float = if (collapseProgress == null) {
        val fade = animateFloatAsState(
            if (scrolled) 1f else 0f, tween(100, easing = LinearEasing), label = "scroll header",
        )
        val animatedProgress: () -> Float = { fade.value }
        animatedProgress
    } else collapseProgress
    Box(Modifier.glassSource(source)) {
        content()
        Spacer(Modifier.matchParentSize().drawWithCache {
            val height = (inset.calculateTopPadding() + 22.dp).toPx().coerceAtMost(size.height)
            // Use the surface band from HyperEars for every native scroll header.
            val brush = Brush.verticalGradient(
                0f to paper,
                .45f to paper.copy(alpha = .96f),
                .60f to paper.copy(alpha = .92f),
                .70f to paper.copy(alpha = .84f),
                .80f to paper.copy(alpha = .64f),
                1f to paper.copy(alpha = 0f),
                endY = height.coerceAtLeast(1f),
            )
            onDrawBehind {
                val alpha = progress().coerceIn(0f, 1f)
                if (height > 0f && alpha > 0f) drawRect(brush, size = Size(size.width, height), alpha = alpha)
            }
        })
    }
}
