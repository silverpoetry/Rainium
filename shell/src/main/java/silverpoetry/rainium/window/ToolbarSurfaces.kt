package silverpoetry.rainium.window

import silverpoetry.rainium.design.LocalWallpaperInk
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.roundToInt
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.browser.BrowserCommand.*
import silverpoetry.rainium.design.NavigationSurface
import silverpoetry.rainium.design.FloatingSurface
import silverpoetry.rainium.design.FloatingSurfaceOutsets

/** Width, hit targets and glass use the same integer edge, including on fractional densities. */
@Stable
internal class HistoryMotion(val pair: HistoryPair, private val progress: State<Float>, val enabled: Boolean) {
    val visible by derivedStateOf { progress.value > 0f }

    fun delta(density: Density): Int = with(density) {
        val width = HistoryPair.BUTTON.dp.roundToPx()
        (progress.value * width).roundToInt() - if (pair.inserted) 0 else width
    }

    fun Modifier.slot(cell: ToolbarFit.Cell): Modifier {
        if (cell.command != FORWARD) return width(HistoryPair.BUTTON.dp)
        return clipToBounds().layout { measurable, constraints ->
            val full = HistoryPair.BUTTON.dp.roundToPx()
            val child = measurable.measure(constraints.copy(minWidth = full, maxWidth = full))
            val shown = (progress.value * full).roundToInt()
            layout(shown, child.height) {
                child.placeRelativeWithLayer(0, 0) {
                    val fraction = progress.value
                    alpha = fraction
                    scaleX = .72f + .28f * fraction
                    scaleY = scaleX
                }
            }
        }.then(if (enabled) Modifier else Modifier.clearAndSetSemantics {}.blockMovingTouches(true))
    }
}

@Composable
internal fun rememberHistoryMotion(fit: ToolbarFit, editing: Boolean, enabled: Boolean): HistoryMotion? {
    if (editing) return null
    val pair = remember(fit) { HistoryPair.forBar(fit) } ?: return null
    // A manually placed Forward is part of the layout, even with no forward entry.
    if (!pair.inserted) return null
    val progress = animateFloatAsState(if (enabled) 1f else 0f, BrowserMotion.step(), label = "Forward")
    return remember(pair, progress, enabled) { HistoryMotion(pair, progress, enabled) }
}

internal fun Modifier.beforeTabletAddress(top: TabletBar, history: HistoryMotion?): Modifier =
    layout { measurable, constraints ->
        val width = (top.beforeAddress.dp.roundToPx() - (history?.delta(this) ?: 0)).coerceAtLeast(0)
        val spacer = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
        layout(width, spacer.height) { spacer.place(0, 0) }
    }

internal fun Modifier.retreat(progress: State<Float>?, tabs: Boolean = false, tablet: Boolean = false): Modifier {
    if (progress == null) return this
    return graphicsLayer {
        val p = progress.value
        alpha = (1f - p / DockMotion.COMPACT).coerceIn(0f, 1f)
        if (tablet) translationY = -(TabletNavigationHeight - CompactTabletHeight).toPx() * p / 2f
        outsets = FloatingSurfaceOutsets
        if (tabs) {
            // Keep the entire strip between the moving address and the viewport
            // until it fades. A translation alone crops titles halfway through.
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(.5f, 0f)
            translationY = -(TabletNavigationHeight - CompactTabletHeight).toPx() * p
            scaleX = 1f - p
            scaleY = scaleX
        }
    }
}

/** Draw the host once. Only the glass changes bounds during a scroll. The origin
 * keeps a stable text layout, moving from its usable slot to the viewport centre. */
@Composable
internal fun ToolbarSurfaces(
    fit: ToolbarFit, commands: CommandContext, actions: BrowserActions, history: HistoryMotion?,
    motion: DockMotion?, shortcut: Boolean, loading: Boolean, editingAddress: Boolean,
    modifier: Modifier, compactHost: Boolean, label: String, caution: String?, swipe: silverpoetry.rainium.browser.BrowserCommand?,
) {
    val top = fit.tabletBar
    val wide = top != null
    val color = if (wide) MaterialTheme.colorScheme.tabletControl else dockColor(commands.mode)
    val ink = LocalWallpaperInk.current ?: MaterialTheme.colorScheme.onSurface
    val privateMode = commands.mode == BrowsingMode.PRIVATE
    val liquid = actions.options[Option.LIQUID_BAR] && actions.options[Option.DOCK_BLUR]
    val lens = remember(actions.gestures, wide, liquid) {
        { if (liquid && !wide) actions.gestures.refraction else 0f }
    }
    val hasIcon = motion != null && !privateMode && caution == null && !compactHost
    val compact = motion?.compact == true
    val slot = fit.addressIndex
    val pageStart = slot - fit.navigationCount + if (wide) fit.pinned.size else 0
    val pageEnd = fit.cells.lastIndex - slot - fit.toolCount + if (shortcut) 1 else 0
    Layout(modifier = Modifier.fillMaxWidth().height(if (wide) TabletNavigationHeight else NavigationRowHeight),
        content = {
            Box { if (fit.navigationCount > 0) FloatingSurface(Modifier.fillMaxSize(), color) {} }
            Box { if (fit.toolCount > 0 || top?.newTab == true) FloatingSurface(Modifier.fillMaxSize(), color) {} }
            // Keep measuring the source slot while its editor is visible. The
            // address, favicon and compact hit target belong to one owner.
            Box(if (wide) modifier else Modifier) {
                if (!editingAddress) NavigationSurface(Modifier.fillMaxSize(), color, liquid, lens) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                        // A red warning over a red wallpaper must remain readable.
                        if (caution != null && !privateMode && liquid) {
                            Spacer(Modifier.matchParentSize().background(
                                MaterialTheme.colorScheme.errorContainer.copy(alpha = .88f), CircleShape))
                        }
                        PageProgress(loading, Modifier.retreat(motion?.progress))
                    }
                }
            }
            if (motion != null && !editingAddress) {
                Box(Modifier.clearAndSetSemantics {}) {
                    Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, color = when {
                            privateMode -> PrivateBarInk
                            caution != null && liquid -> MaterialTheme.colorScheme.onErrorContainer
                            caution != null -> MaterialTheme.colorScheme.error
                            else -> ink
                        })
                }
                Box(Modifier.clearAndSetSemantics {}) {
                    if (hasIcon) OriginIcon(commands.state.selected?.let { commands.state.origins[it.id] },
                        Modifier.size(18.dp)) {}
                }
                if (compact) Box(Modifier.clip(CircleShape).semantics { contentDescription = label }
                    .swipeTarget(actions.gestures, silverpoetry.rainium.browser.BrowserCommand.ADDRESS,
                            swipe?.let { if (it == silverpoetry.rainium.browser.BrowserCommand.NEW_TAB)
                                silverpoetry.rainium.browser.BrowserCommand.newTab(commands.mode) else it }, !wide)
                    .clickable(role = Role.Button, onClickLabel = if (wide) "展开顶栏" else "展开底栏",
                        onClick = motion::expand))
            }
        }
    ) { children, constraints ->
        val p = motion?.progress?.value ?: 0f
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val button = 48.dp.roundToPx()
        val gap = fit.gapDp.dp.roundToPx()
        val change = history?.delta(this) ?: 0
        val baseStart = fit.navigationCount * button
        val start = baseStart + change
        val end = (fit.toolCount + if (top?.newTab == true) 1 else 0) * button
        val left = if (top != null) baseStart + top.beforeAddress.dp.roundToPx() else if (start > 0) start + gap else 0
        val right = end + (top?.afterAddress?.dp?.roundToPx() ?: if (end > 0) gap else 0)
        val expanded = (width - left - right).coerceAtLeast(0)
        val normalHeight = if (wide) 44.dp.roundToPx() else 50.dp.roundToPx()
        val smallHeight = if (wide) 32.dp.roundToPx() else 34.dp.roundToPx()
        val restingY = height / 2
        val finalY = if (wide) CompactTabletHeight.roundToPx() / 2 else height - CompactBarHeight.roundToPx() / 2
        val cy = lerp(restingY, finalY, p)
        val pillHeight = lerp(normalHeight, smallHeight, p)
        // The tablet row shortens as it moves. Keep every face within the row so only
        // its shadow extends into the page. The phone row keeps its original height.
        val sideHeight = if (wide) pillHeight else normalHeight
        val sideY = (if (wide) cy else restingY) - sideHeight / 2
        val begin = children[0].measure(Constraints.fixed(start, sideHeight))
        val last = children[1].measure(Constraints.fixed(end, sideHeight))
        val before = pageStart * button
        val after = pageEnd * button
        val available = (expanded - before - after - 12.dp.roundToPx()).coerceAtLeast(0)
        val iconSpace = if (hasIcon) 26.dp.roundToPx().coerceAtMost(available) else 0
        val cap = (if (wide) 340.dp else 280.dp).roundToPx()
        val inset = 16.dp.roundToPx()
        val smallScale = .88f
        val maxText = minOf(available - iconSpace, ((cap - 2 * inset) / smallScale).toInt())
        val text = children.getOrNull(3)?.measure(Constraints(maxWidth = maxText, maxHeight = height))
        val icon = children.getOrNull(4)?.measure(Constraints(maxWidth = iconSpace, maxHeight = normalHeight))
        val textWidth = text?.width ?: 0
        val small = maxOf(88.dp.roundToPx(), (textWidth * smallScale).roundToInt() + 2 * inset).coerceAtMost(expanded)
        val pillWidth = lerp(expanded, small, p)
        val pillX = lerp(left, (width - small) / 2, p)
        val surface = children[2].measure(Constraints.fixed(pillWidth, pillHeight))
        val target = children.getOrNull(5)?.measure(Constraints.fixed(pillWidth,
            if (wide) CompactTabletHeight.roundToPx() else CompactBarHeight.roundToPx()))
        layout(width, height) {
            val sideOpacity = (1f - p / DockMotion.COMPACT).coerceIn(0f, 1f)
            if (sideOpacity > 0f) {
                // Alpha below one makes Compose flatten each group into a bounded texture.
                // Keep the shadow in that texture on both sides, including during reversals.
                val fade: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit = {
                    outsets = FloatingSurfaceOutsets
                    alpha = sideOpacity
                }
                begin.placeRelativeWithLayer(0, sideY, layerBlock = fade)
                last.placeRelativeWithLayer(width - end, sideY, layerBlock = fade)
            }
            if (liquid && !wide) {
                surface.placeRelativeWithLayer(pillX, cy - pillHeight / 2) {
                    val pull = lens()
                    translationX = pull * 3.dp.toPx()
                    scaleX = 1f - kotlin.math.abs(pull) * .012f
                    scaleY = 1f + kotlin.math.abs(pull) * .09f
                    outsets = FloatingSurfaceOutsets
                }
            } else surface.placeRelative(pillX, cy - pillHeight / 2)
            if (text != null) {
                val hostStart = left + before + 6.dp.roundToPx() + iconSpace
                val room = (available - iconSpace - textWidth).coerceAtLeast(0)
                val from = if (wide) ((width - textWidth) / 2).coerceIn(hostStart, hostStart + room)
                    else hostStart + room / 2
                val x = lerp(from, (width - textWidth) / 2, p)
                text.placeRelativeWithLayer(x, cy - text.height / 2) {
                    translationX = lens() * 7.dp.toPx()
                    scaleX = lerp(1f, smallScale, p)
                    scaleY = scaleX
                }
                if (hasIcon && icon != null && sideOpacity > 0f) {
                    icon.placeRelativeWithLayer(x - iconSpace, cy - icon.height / 2) {
                        translationX = lens() * 7.dp.toPx()
                        alpha = sideOpacity
                    }
                }
            }
            target?.placeRelative(pillX, cy - target.height / 2)
        }
    }
}
