package silverpoetry.rainium.window

import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import kotlin.math.roundToInt
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.browser.BrowserCommand.*
import silverpoetry.rainium.design.FloatingSurface
import silverpoetry.rainium.design.FloatingSurfaceOutsets

internal val CompactBarHeight = 48.dp

internal fun addressHost(address: String) = address.substringAfter("://")
    .substringBefore('/').substringBefore('?').substringBefore('#').substringAfterLast('@')

@Composable
internal fun dockColor(mode: BrowsingMode): Color {
    val colors = MaterialTheme.colorScheme
    return (if (mode == BrowsingMode.PRIVATE) colors.surfaceContainerHigh else colors.surface)
        .copy(alpha = 1f)
}

private fun CommandContext.compactHost(): Pair<String, Boolean> {
    val caution = when {
        state.connection == Connection.DANGEROUS -> "不安全 · "
        state.connection == Connection.WARNING -> "注意 · "
        state.address.startsWith("http://", true) -> "HTTP · "
        else -> ""
    }
    val privateMode = mode == BrowsingMode.PRIVATE
    val host = addressHost(state.address).ifEmpty { "地址栏" }
    val label = (if (privateMode) "无痕 · " else "") + caution + host
    return label to caution.isNotEmpty()
}

internal val CompactTabletHeight = 38.dp

/** Chrome and the AndroidView must use exactly the same rounded pixel displacement.
 * Expand the web viewport before revealing more of it. On the way back wait until
 * covered, so reversals never resize the page in the middle of the animation. */
@Stable
internal class TabletCollapse(
    val full: Int, val small: Int, val progress: State<Float>,
) {
    val atFullHeight by derivedStateOf { progress.value == 0f }

    fun heightPx() = full - ((full - small) * progress.value.coerceIn(0f, 1f)).roundToInt()
}

@Composable
internal fun rememberTabletCollapse(motion: State<Float>, tabs: Boolean): TabletCollapse {
    val density = LocalDensity.current
    return remember(density, tabs, motion) {
        with(density) {
            // The navigation row and the strip are separately rounded layout nodes.
            TabletCollapse(TabletNavigationHeight.roundToPx() + if (tabs) TabletStripHeight.roundToPx() else 0,
                CompactTabletHeight.roundToPx(), motion)
        }
    }
}

@Composable
internal fun CollapsibleTabletBar(
    transition: TabletCollapse, grouped: Boolean, compact: Boolean, commands: CommandContext, expand: () -> Unit,
    content: @Composable () -> Unit,
) {
    val hidden = Modifier.clearAndSetSemantics {}.focusProperties { canFocus = false }
    // Always measure the controls at their resting size. Only the space presented
    // to the browser column changes; buttons and tab titles cannot wrap mid-flight.
    val movingRow = Modifier.fillMaxWidth().layout { measurable, constraints ->
        val child = measurable.measure(constraints.copy(minHeight = 0, maxHeight = transition.full))
        layout(child.width, transition.heightPx().coerceIn(constraints.minHeight, constraints.maxHeight)) {
            child.place(0, 0)
        }
    }
    // Floating surfaces draw past their measured height. Only the outgoing fixed
    // toolbar needs a hard crop. Keep the compact pill outside that crop as well.
    if (grouped) {
        Column(movingRow) { content() }
        return
    }
    Box(Modifier.fillMaxWidth()) {
        Column(Modifier.clipToBounds().then(movingRow)
            .then(if (compact) hidden.blockMovingTouches(true) else Modifier)
            .graphicsLayer {
                val p = transition.progress.value.coerceIn(0f, 1f)
                transformOrigin = TransformOrigin(.5f, 0f)
                alpha = (1f - 1.7f * p).coerceIn(0f, 1f)
                scaleX = 1f - p * .22f
                scaleY = 1f - p * .20f
                translationY = -5.dp.toPx() * p
            }) { content() }
        if (compact || !transition.atFullHeight) {
            val (label, warning) = commands.compactHost()
            val colors = MaterialTheme.colorScheme
            Box(Modifier.fillMaxWidth().height(CompactTabletHeight)
                .then(if (!compact) hidden else Modifier).graphicsLayer {
                    val p = ((transition.progress.value - .30f) / .70f).coerceIn(0f, 1f)
                    outsets = FloatingSurfaceOutsets
                    alpha = p
                    scaleX = .92f + .08f * p
                    scaleY = scaleX
                }, contentAlignment = Alignment.Center) {
                Box(Modifier.padding(horizontal = 12.dp).widthIn(min = 88.dp, max = 340.dp)
                    .fillMaxHeight(), contentAlignment = Alignment.Center) {
                    // Center the text independently of the material's minimum width and padding.
                    FloatingSurface(Modifier.matchParentSize().padding(vertical = 3.dp), colors.surfaceContainer) {
                        Spacer(Modifier.fillMaxSize())
                    }
                    Text(label, Modifier.padding(horizontal = 16.dp).clearAndSetSemantics {},
                        textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (warning) colors.error else colors.onSurface)
                    if (compact) Box(Modifier.matchParentSize().clip(CircleShape)
                        .semantics { contentDescription = label }
                        .clickable(role = Role.Button, onClickLabel = "展开顶栏", onClick = expand))
                }
            }
        }
    }
}
