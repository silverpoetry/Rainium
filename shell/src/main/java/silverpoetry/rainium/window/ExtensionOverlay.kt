package silverpoetry.rainium.window

import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import silverpoetry.rainium.design.LocalMiuix
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import silverpoetry.rainium.browser.ExtensionPanel

@Composable
internal fun ExtensionOverlay(panel: ExtensionPanel, content: android.view.View, wide: Boolean, actions: BrowserActions, dismiss: () -> Unit) {
    // Chromium can signal load before the first auto-resize. Keep the renderer
    // attached offscreen until measured. Viewport-sized popups may never resize.
    val measured = panel.contentWidth != null && panel.contentHeight != null
    var useFallback by remember(panel.instance) { mutableStateOf(false) }
    LaunchedEffect(panel.loading, measured) {
        if (!panel.loading && !measured) {
            kotlinx.coroutines.delay(90)
            useFallback = true
        }
    }
    val ready = measured || useFallback
    val motion = rememberPanelMotion(ready, dismiss)
    BackHandler(onBack = motion::close)
    Box(Modifier.fillMaxSize()) {
        val scheme = MaterialTheme.colorScheme
        val miuix = LocalMiuix.current
        val density = LocalDensity.current
        val background = if (miuix) scheme.surface else scheme.surfaceContainerLow
        Box(Modifier.fillMaxSize()
            .graphicsLayer { alpha = (if (miuix) .14f else .32f) * motion.progress }.background(scheme.scrim)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null,
                onClickLabel = "关闭扩展", onClick = motion::close))
        // A full-width sheet covers the gesture strip. A narrower popup
        // floats above it and leaves the area outside available for dismissal.
        val safe = WindowInsets.safeDrawing
        val sides = if (wide) safe else safe.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
        val bottom = if (wide) 0.dp else with(density) {
            (safe.getBottom(this) - WindowInsets.ime.getBottom(this)).coerceAtLeast(0).toDp()
        }
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(sides).imePadding()) {
            val sideGap = 12.dp
            val available = (maxWidth - if (wide) sideGap * 2 else 0.dp).coerceAtLeast(0.dp)
            val requested = panel.contentWidth?.let { with(density) { it.toDp() } }
            val panelWidth = (requested ?: if (wide) 408.dp else available)
                .coerceIn(minOf(184.dp, available), available)
            val floating = !wide && available - panelWidth >= sideGap * 2
            val bottomGap = if (floating) bottom + 8.dp else 0.dp
            val shadowRoom = 24.dp
            val top = if (wide && maxHeight >= 520.dp) TabletNavigationHeight + 8.dp else 0.dp
            val header = 58.dp
            val footer = if (wide || floating) 16.dp else bottom
            val space = (maxHeight - top - bottomGap - if (wide) sideGap else 0.dp).coerceAtLeast(0.dp)
            val limit = minOf(space, if (wide) 620.dp else maxHeight * .90f)
            val natural = panel.contentHeight?.let { with(density) { it.toDp() } + header + footer }
            val fallback = if (wide) 568.dp else (maxHeight * .74f).coerceIn(380.dp, 660.dp)
            val height = (natural ?: fallback).coerceIn(minOf(header + 48.dp + footer, limit), limit)
            val bounds = if (wide) Modifier.align(Alignment.TopEnd).padding(top = top, end = sideGap)
                .width(panelWidth).height(height)
            else Modifier.align(Alignment.BottomCenter).padding(bottom = bottomGap)
                .width(panelWidth).height(height)
            val shape = if (wide || floating) RoundedCornerShape(24.dp)
                else RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
            // Keep the renderer attached at its final width while it measures.
            // Move the AndroidView and the native surface together, never resize
            // a live Chromium viewport on every animation frame.
            val placement = bounds.offset {
                val remaining = 1f - motion.progress
                if (wide) IntOffset(((panelWidth + sideGap + shadowRoom).toPx() * remaining).roundToInt(), 0)
                else IntOffset(0, ((height + bottomGap + shadowRoom).toPx() * remaining).roundToInt())
            }.blockMovingTouches(motion.closing).then(if (ready && !motion.closing) Modifier.semantics { paneTitle = "扩展操作" }
                else Modifier.clearAndSetSemantics {})
            if (!ready) {
                var delayed by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { kotlinx.coroutines.delay(240); delayed = true }
                if (delayed) CircularProgressIndicator(Modifier.align(Alignment.Center).size(28.dp),
                    strokeWidth = 3.dp)
            }
            Surface(placement, shape = shape,
                color = background, contentColor = scheme.onSurface, shadowElevation = 8.dp) {
                Column {
                    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp).heightIn(min = 56.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        ExtensionIcon(actions, panel.shortcut)
                        Text(panel.shortcut.label, Modifier.weight(1f), maxLines = 1,
                            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        IconButton(onClick = motion::close) {
                            Icon(painterResource(R.drawable.ic_close), "关闭扩展面板")
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(2.dp)) {
                        PageProgress(panel.loading)
                    }
                    AndroidView(factory = { context -> FrameLayout(context).apply { addView(content) } },
                        modifier = Modifier.fillMaxWidth().weight(1f), onRelease = { it.removeAllViews() })
                    Spacer(Modifier.fillMaxWidth().height(footer))
                }
            }
        }
    }
}
