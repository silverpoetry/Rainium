package silverpoetry.rainium.design

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassPopupSizing
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor

@Stable
class ToolbarPopupAnchor internal constructor(internal val trigger: GlassPopupAnchor) {
    val button = Modifier.glassPopupAnchor(trigger, 24.dp)
}

@Composable
fun rememberToolbarPopupAnchor(): ToolbarPopupAnchor? {
    if (!LocalMiuix.current) return null
    val trigger = rememberGlassPopupAnchor()
    return remember(trigger) { ToolbarPopupAnchor(trigger) }
}

/** Use the same button, panel and content transitions as primary command menus. */
@Composable
fun BoxScope.ToolbarPopup(
    anchor: ToolbarPopupAnchor, show: Boolean, onDismissRequest: () -> Unit,
    width: Dp, wide: Boolean, modifier: Modifier, onMeasured: (Size) -> Unit,
    icon: @Composable () -> Unit, content: @Composable () -> Unit,
) {
    val height = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    GlassTransformPopup(
        show = show,
        onDismissRequest = onDismissRequest,
        anchor = anchor.trigger,
        backdrop = LocalGlassSource.current?.layer, visuals = commandVisuals(),
        anchorContent = {
            Box(Modifier.fillMaxSize().clearAndSetSemantics {}, contentAlignment = Alignment.Center) { icon() }
        },
        modifier = modifier,
        sizing = GlassPopupSizing(minWidth = width, maxWidth = width, maxHeight = height,
            safeMargin = if (wide) 12.dp else 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        cornerRadius = if (wide) 24.dp else 28.dp,
        contentPadding = PaddingValues(0.dp),
        onMeasured = onMeasured,
    ) {
        // The popup content is mounted after the current page and retained through exit.
        OverlayBackHandler { if (show) onDismissRequest() }
        Column(GridViewport(width, height).fillMaxWidth()) { content() }
    }
}

/** BoxWithConstraints must only be measured at its final width. The popup asks
 * for intrinsics through padding and scrolling modifiers that create real
 * layout results, so both axes must use finite window dimensions even here.
 * The scroll viewport caps these estimates at the available safe area. */
private data class GridViewport(val panelWidth: Dp, val windowHeight: Dp) : LayoutModifier {
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = panelWidth.roundToPx()
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = panelWidth.roundToPx()
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = windowHeight.roundToPx()
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = windowHeight.roundToPx()

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val grid = measurable.measure(constraints)
        return layout(grid.width, grid.height) { grid.place(0, 0) }
    }
}
