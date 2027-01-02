package silverpoetry.rainium.design

import silverpoetry.rainium.design.liquid.IosLiquidGlassNavigationBar
import silverpoetry.rainium.design.liquid.LiquidTab
import silverpoetry.rainium.design.liquid.liquidSurface
import android.os.Build
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.shadow.Shadow
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.Dp
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.background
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
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported

/** Consumers live outside the recorded layer. A custom draw block supplies
 * pixels for a separate Android surface without painting them on screen. */
@Stable
class GlassSource internal constructor(internal val layer: LayerBackdrop)

val LocalGlassSource = compositionLocalOf<GlassSource?> { null }

// Non-null only for controls directly over the home artwork. Content and chrome
// pick their ink together, so no frost or contrast fill is needed behind them.
val LocalWallpaperInk = compositionLocalOf<Color?> { null }
val LocalPageInk = compositionLocalOf<Color?> { null }

@Composable
fun controlInk(): Color? = LocalWallpaperInk.current ?: LocalPageInk.current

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

// Unified fallback surface for all floating bars, search capsules and buttons:
// crisp white surface in Light Mode, raised surfaceContainer in Dark and Private modes.
val ColorScheme.floatingControlColor: Color
    get() = (if (surface.luminance() > .5f) surface else surfaceContainer).copy(alpha = 1f)

// A floating control uses a hollowed 24dp drop shadow (+ 4dp Y offset).
// Reserve generous outsets so animated GraphicsLayers never clip the 3D shadow.
private val controlShadow = GlassShadows.Float
val FloatingSurfaceOutsets = LayerOutsets(
    maxOf(56.dp, ((controlShadow.radius + maxOf(kotlin.math.abs(controlShadow.offsetX),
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
    val source = LocalGlassSource.current
    if (source != null && LocalLiquidGlass.current) {
        Box(modifier.liquidSurface(source.layer)) { content() }
        return
    }
    GlassFloatingToolbar(
        modifier = modifier,
        backdrop = source?.layer,
        cornerRadius = 32.dp,
        outSidePadding = PaddingValues(0.dp),
        style = toolbarStyle(),
        material = toolbarMaterial(),
        fill = color,
        shadow = controlShadow,
        content = content,
    )
}

/** Only the material is refracted. Toolbar text and controls live above this
 * surface. Reuse the same bounded backdrop, including during collapse. */
@Composable
fun NavigationSurface(
    modifier: Modifier, color: Color, liquid: Boolean,
    drag: () -> Float = { 0f }, content: @Composable () -> Unit,
) {
    val source = LocalGlassSource.current
    if (liquid && LocalLiquidGlass.current && source != null) {
        Box(modifier.liquidSurface(source.layer, drag = drag)) { content() }
    } else {
        FloatingSurface(modifier, color) { Box(Modifier.fillMaxSize()) { content() } }
    }
}

/** Glyphs are the affordance. A disabled action changes only the ink, so a
 * neighbour's material doesn't jump as a draft becomes undoable. */
@Composable
fun FloatingIcon(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.floatingControlColor,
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
    if (LocalLiquidGlass.current) return liquidSurface(source.layer, shape, popup)
    val visuals = if (popup) commandVisuals()
        else GlassPopupDefaults.visuals(style = toolbarStyle(), material = toolbarMaterial())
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
        if (LocalLiquidGlass.current && labels.size > 1) {
            IosLiquidGlassNavigationBar(
                remember(labels) { labels.map { LiquidTab(it) } }, index, onSelect,
                source.layer, modifier = modifier, height = height,
            )
            return
        }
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

/** Always float on the same outline. Standard blur needs only a source.
 * The whole media overlay uses the dark palette, including popup controls. */
@Composable
fun Modifier.playbackSurface(shape: Shape = CircleShape, popup: Boolean = false): Modifier {
    val source = LocalGlassSource.current
    if (source != null && LocalLiquidGlass.current) {
        return liquidSurface(source.layer, shape, popup = popup, lightContent = true).clip(shape)
    }
    val raised = dropShadow(shape, Shadow(radius = 10.dp, color = Color.Black, alpha = .18f))
        .border(1.dp, Color.White.copy(alpha = .14f), shape)
    if (source == null) {
        return raised.clip(shape).background(if (popup) MaterialTheme.colorScheme.surface
            else Color(0xFF202125).copy(alpha = .74f))
    }
    return raised.drawBackdrop(
        backdrop = source.layer, shape = { shape },
        effects = { blur((if (popup) 22.dp else 13.dp).toPx()) },
        onDrawSurface = { drawRect(Color(0xFF1E2024).copy(alpha = if (popup) .72f else .55f)) },
    )
}
