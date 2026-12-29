package silverpoetry.rainium.design

import android.os.Build
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.Dp
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.LayerOutsets
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.glassSurface
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassFloatingToolbar
import top.yukonga.miuix.kmp.glass.glassShadow
import top.yukonga.miuix.kmp.glass.glass
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.GlassStyles
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported

/** Consumers live outside the recorded layer. A custom draw block supplies
 * pixels for a separate Android surface without painting them on screen. */
@Stable
class GlassSource internal constructor(internal val layer: LayerBackdrop)

val LocalGlassSource = compositionLocalOf<GlassSource?> { null }

@Composable
fun supportsGlass(): Boolean = Build.VERSION.SDK_INT >= 33 && LocalMiuix.current && LocalView.current.isHardwareAccelerated &&
    isRuntimeShaderSupported()

@Composable
fun rememberGlassSource(draw: (DrawScope.() -> Unit)? = null): GlassSource {
    check(Build.VERSION.SDK_INT >= 33)
    val layer = rememberLayerBackdrop(onDrawUnderlay = draw)
    return remember(layer) { GlassSource(layer) }
}

fun Modifier.glassSource(source: GlassSource?): Modifier =
    if (source == null) this else layerBackdrop(source.layer)

// A floating control uses the navigation capsule's shadow, including on a solid backdrop.
// Animate the whole material in one layer. Reserve paint outside its shape without changing
// local coordinates, hit targets, or the area sampled from the page.
private val controlShadow = GlassShadows.Float
val FloatingSurfaceOutsets = LayerOutsets(
    maxOf(8.dp, ((controlShadow.radius + maxOf(kotlin.math.abs(controlShadow.offsetX),
        kotlin.math.abs(controlShadow.offsetY))) / GlassDefaults.SourceDensity).dp)
)

/** A browser has actions and an editable URL, not mutually exclusive destinations.
 * Use MIUIX's free-content glass toolbar with the navigation bar's material. */
@Composable
fun FloatingSurface(modifier: Modifier, color: Color, content: @Composable () -> Unit) {
    if (Build.VERSION.SDK_INT < 33 || !LocalMiuix.current) {
        Surface(modifier, shape = CircleShape, color = color, shadowElevation = 3.dp, content = content)
        return
    }
    GlassFloatingToolbar(
        modifier = modifier,
        backdrop = LocalGlassSource.current?.layer,
        cornerRadius = 32.dp,
        outSidePadding = PaddingValues(0.dp),
        material = GlassNavigationBarDefaults.material(),
        fill = color,
        shadow = controlShadow,
        content = content,
    )
}

/** Only the material is refracted. Toolbar text and controls live above this
 * surface. Reuse the same bounded backdrop, including during collapse. */
@Composable
fun NavigationSurface(modifier: Modifier, color: Color, liquid: Boolean, content: @Composable () -> Unit) {
    val source = LocalGlassSource.current
    if (!liquid || source == null || !supportsGlass()) {
        FloatingSurface(modifier, color, content)
        return
    }
    val shape = remember { GlassShape(32.dp) }
    val normal = GlassNavigationBarDefaults.material()
    val material = remember(normal) { normal.copy(blurRadius = 5.dp) }
    Box(modifier.glassShadow(shape, controlShadow)
        .glass(backdrop = source.layer, shape = shape, style = GlassStyles.BionicMediumThin,
            material = material, shading = true)
        .clip(shape)) { content() }
}

/** Glyphs are the affordance. A disabled action changes only the ink, so a
 * neighbour's material doesn't jump as a draft becomes undoable. */
@Composable
fun FloatingIcon(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    FloatingSurface(modifier.size(48.dp), containerColor) {
        IconButton(onClick, modifier = Modifier.fillMaxSize(), enabled = enabled,
            colors = IconButtonDefaults.iconButtonColors(contentColor = colors.onSurface,
                disabledContentColor = colors.onSurface.copy(alpha = .38f)), content = content)
    }
}

/** Larger, text-heavy menus use MIUIX's popup material. Search uses the
 * thinner material of the toolbar it expanded from. */
@Composable
fun Modifier.browserGlass(shape: Shape, popup: Boolean = true): Modifier {
    val source = LocalGlassSource.current ?: return this
    val visuals = if (popup) GlassPopupDefaults.visuals()
        else GlassPopupDefaults.visuals(material = GlassNavigationBarDefaults.material())
    return then(glassSurface(source.layer, visuals)(shape))
}

/** The active segment moves independently of its track. Use the same
 * geometry when glass is turned off or the window cannot sample a layer. */
@Composable
fun BrowserSegments(
    labels: List<String>, index: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier,
    height: Dp = 48.dp,
) {
    val source = LocalGlassSource.current
    val scheme = MaterialTheme.colorScheme
    if (source != null && Build.VERSION.SDK_INT >= 33) {
        GlassSegmentedTabRow(labels, index, onSelect, source.layer,
            modifier = modifier, height = height, selectedContentColor = scheme.onSurface,
            contentColor = scheme.onSurfaceVariant)
    } else {
        Box(modifier.height(height).shadow(3.dp, CircleShape).clip(CircleShape)) {
            top.yukonga.miuix.kmp.basic.TabRow(labels, index, onSelect, height = height,
                minWidth = 48.dp, maxWidth = 186.dp, cornerRadius = height / 2, itemSpacing = 0.dp)
        }
    }
}
