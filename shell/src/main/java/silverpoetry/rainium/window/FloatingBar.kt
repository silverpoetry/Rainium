package silverpoetry.rainium.window

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import kotlinx.coroutines.launch
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import kotlin.math.roundToInt
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.browser.BrowserCommand.*
import silverpoetry.rainium.design.FloatingSurface
import silverpoetry.rainium.design.FloatingSurfaceOutsets
import kotlin.math.abs

internal val CompactBarHeight = 48.dp

internal fun addressHost(address: String) = address.substringAfter("://")
    .substringBefore('/').substringBefore('?').substringBefore('#').substringAfterLast('@')

@Composable
internal fun dockColor(mode: BrowsingMode): Color {
    val colors = MaterialTheme.colorScheme
    return (if (mode == BrowsingMode.PRIVATE) colors.surfaceContainerHigh else colors.surface)
        .copy(alpha = 1f)
}

/** Direct manipulation is limited to the address pill. Tap and hold retain
 * their configured actions, and a swipe never enters the other privacy mode. */
@Composable
internal fun Modifier.dockGestures(actions: BrowserActions): Modifier {
    val direction = LocalLayoutDirection.current
    val motion = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val scope = rememberCoroutineScope()
    var movement by remember { mutableStateOf<Offset?>(null) }
    return graphicsLayer {
        val delta = movement ?: motion.value
        translationX = (delta.x * .38f).coerceIn(-30.dp.toPx(), 30.dp.toPx())
        translationY = (delta.y * .28f).coerceIn(-12.dp.toPx(), 12.dp.toPx())
    }.pointerInput(actions, direction) {
        val horizontal = 36.dp.toPx()
        val vertical = 28.dp.toPx()
        fun release(cancel: Boolean) {
            val delta = movement ?: return
            val x = if (direction == LayoutDirection.Ltr) delta.x else -delta.x
            scope.launch {
                motion.snapTo(delta)
                movement = null
                motion.animateTo(Offset.Zero, spring(.87f, 550f))
            }
            if (!cancel) when {
                -delta.y >= vertical && -delta.y > abs(x) -> actions.run(TABS)
                abs(x) >= horizontal && abs(x) > abs(delta.y) -> actions.run(if (x < 0f) NEXT_TAB else PREVIOUS_TAB)
            }
        }
        detectDragGestures(
            onDragStart = { movement = Offset.Zero },
            onDragCancel = { release(true) },
            onDragEnd = { release(false) },
        ) { change, delta ->
            change.consume()
            movement = (movement ?: Offset.Zero) + delta
        }
    }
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
                    FloatingSurface(Modifier.matchParentSize().padding(vertical = 3.dp), colors.tabletControl) {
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
