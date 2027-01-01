package silverpoetry.rainium.design

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// A raised control is an opaque foreground sibling of the fading list.
// No graphics layer from a page, dialog or website can participate here.
internal val LocalHeaderRaised = compositionLocalOf { false }

@Composable
fun Modifier.headerControl(): Modifier =
    dropShadow(CircleShape, Shadow(radius = 7.dp, color = Color.Black, alpha = .08f))
        .background(MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 1f), CircleShape)

/** The fade belongs to the scrolling surface, below every fixed control. */
@Composable
internal fun HeaderFade(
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
    Box {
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
