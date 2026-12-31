package silverpoetry.rainium.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassStyles
import kotlin.math.abs

val LocalLiquidGlass = compositionLocalOf { false }
val LocalStrongGlassBlur = compositionLocalOf { false }

@Composable
internal fun toolbarStyle() =
    if (LocalLiquidGlass.current) GlassStyles.BionicMediumNormalMotion else GlassDefaults.Style

@Composable
internal fun toolbarMaterial() = GlassNavigationBarDefaults.material().let { standard ->
    if (LocalLiquidGlass.current) standard.copy(blurRadius = if (LocalStrongGlassBlur.current) 14.dp else 5.dp)
    else standard
}

@Composable
internal fun commandVisuals() = if (LocalLiquidGlass.current) {
    GlassPopupDefaults.visuals(
        style = toolbarStyle(),
        material = GlassPopupDefaults.material().copy(blurRadius = if (LocalStrongGlassBlur.current) 32.dp else 16.dp),
    )
} else GlassPopupDefaults.visuals()

// MIUIX refracts the underlying toolbar. Move just the highlight over it so
// a swipe never needs a second capture of the page or a new shader.
@Composable
internal fun BoxScope.TravelingHighlight(drag: () -> Float) {
    val ink = MaterialTheme.colorScheme.onSurface
    val wash = remember(ink) {
        Brush.verticalGradient(listOf(Color.White.copy(.34f), ink.copy(.045f), Color.White.copy(.12f)))
    }
    val rim = remember(ink) {
        Brush.verticalGradient(listOf(Color.White.copy(.82f), ink.copy(.09f), Color.White.copy(.6f)))
    }
    Box(Modifier.align(Alignment.Center).fillMaxHeight(.95f).fillMaxWidth(.56f)
        .graphicsLayer {
            val pull = drag().coerceIn(-1f, 1f)
            val stretch = abs(pull)
            translationX = pull * size.width * .37f
            scaleX = .88f + .16f * stretch
            scaleY = .88f + .16f * stretch
            alpha = (stretch * 4f).coerceAtMost(1f)
        }
        .background(wash, CircleShape)
        .border(1.dp, rim, CircleShape))
}
