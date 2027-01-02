package silverpoetry.rainium.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.design.liquid.liquidSurfaceTint
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.material.GlassColorBlendMode
import top.yukonga.miuix.kmp.material.GlassColorLayer
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassMaterial
import top.yukonga.miuix.kmp.theme.MiuixTheme

val LocalLiquidGlass = compositionLocalOf { false }
/** Unit interval. The old light/strong preference is converted only at the storage boundary. */
val LocalGlassSoftness = compositionLocalOf { .55f }

// A shallow start keeps the clear end finely controllable while default 55% yields 2dp bar blur
// (4dp for text-heavy popups), preserving crisp center legibility and smooth rim refraction.
internal fun glassBlurDp(softness: Float, popup: Boolean = false): Float {
    val t = softness.coerceIn(0f, 1f)
    val diffusion = t * (1.6f + 6.732f * t * t)
    return if (popup) 2f + diffusion else diffusion
}

internal fun toolbarStyle() = GlassDefaults.Style

@Composable
internal fun toolbarMaterial() = GlassNavigationBarDefaults.material()

@Composable
internal fun commandVisuals() = if (LocalLiquidGlass.current) {
    val radius = glassBlurDp(LocalGlassSoftness.current, popup = true)
    val tint = liquidSurfaceTint(MiuixTheme.colorScheme.surface.luminance() < .5f, popup = true)
    val material = remember(tint, radius) {
        GlassMaterial(radius.dp, GlassColorLayer(tint, GlassColorBlendMode.SrcOver))
    }
    GlassPopupDefaults.visuals(material = material)
} else GlassPopupDefaults.visuals()
