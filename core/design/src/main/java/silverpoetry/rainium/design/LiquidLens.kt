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
val LocalStrongGlassBlur = compositionLocalOf { false }

internal fun toolbarStyle() = GlassDefaults.Style

@Composable
internal fun toolbarMaterial() = GlassNavigationBarDefaults.material()

@Composable
internal fun commandVisuals() = if (LocalLiquidGlass.current) {
    val tint = MiuixTheme.colorScheme.surfaceContainer.copy(alpha = .72f)
    val strong = LocalStrongGlassBlur.current
    val material = remember(tint, strong) {
        GlassMaterial(if (strong) 24.dp else 12.dp, GlassColorLayer(tint, GlassColorBlendMode.SrcOver))
    }
    GlassPopupDefaults.visuals(material = material)
} else GlassPopupDefaults.visuals()
