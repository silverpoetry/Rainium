package silverpoetry.rainium.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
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

// A shallow start makes small differences at the clear end controllable.
// Menus keep a legibility floor even with a fully clear floating toolbar.
internal fun glassBlurDp(softness: Float, popup: Boolean = false): Float {
    val t = softness.coerceIn(0f, 1f)
    val diffusion = t * (3.4f + 9.6f * t)
    return if (popup) 4f + 1.25f * diffusion else diffusion
}

internal fun toolbarStyle() = GlassDefaults.Style

@Composable
internal fun toolbarMaterial() = GlassNavigationBarDefaults.material()

@Composable
internal fun commandVisuals() = if (LocalLiquidGlass.current) {
    val radius = glassBlurDp(LocalGlassSoftness.current, popup = true)
    val tint = MiuixTheme.colorScheme.surface.copy(alpha = .62f)
    val material = remember(tint, radius) {
        GlassMaterial(radius.dp, GlassColorLayer(tint, GlassColorBlendMode.SrcOver))
    }
    GlassPopupDefaults.visuals(material = material)
} else GlassPopupDefaults.visuals()
