package silverpoetry.rainium.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.squircle.squircleClip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.layout.BottomSheetOverlayLayout
import top.yukonga.miuix.kmp.layout.SheetMotion
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val LocalSheet = staticCompositionLocalOf { false }

typealias SheetFinish = (afterClose: () -> Unit) -> Unit

/** Home editing has its own back/undo controls. It still uses the same bottom surface and exit. */
@Composable
fun EditorSheet(
    title: String, enabled: Boolean, wideWidth: Dp, dismissed: () -> Unit,
    content: @Composable (close: () -> Unit) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = if (maxWidth >= 640.dp) wideWidth else maxWidth
        BrowserSheetHost(title, enabled, dismissed, maxWidth = width, scrollOffset = null) { padding, finish ->
            Column(Modifier.fillMaxWidth().padding(padding)) { content { finish(dismissed) } }
        }
    }
}

/** A selection replaces dismissal, never follows it. Keep the content alive until the host
 * has finished moving it off screen, including when a selection opens the next surface. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrowserSheetHost(
    title: String, enabled: Boolean, onDismissRequest: () -> Unit,
    maxWidth: Dp = 540.dp, scrollOffset: (() -> Float)?,
    content: @Composable (PaddingValues, SheetFinish) -> Unit,
) {
    val outside by rememberUpdatedState(onDismissRequest)
    val canClose by rememberUpdatedState(enabled)
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val finish = remember { { action: () -> Unit ->
        if (canClose && pending == null) pending = action
    } }
    val close = remember { { finish { outside() } } }
    val standard = scrollOffset != null
    val scheme = MaterialTheme.colorScheme
    val gutter = if (standard) 12.dp else 0.dp
    val body: @Composable (PaddingValues) -> Unit = { header ->
        CompositionLocalProvider(LocalSheet provides true, LocalContentColor provides scheme.onSurface) {
            ProvideTextStyle(MaterialTheme.typography.bodyMedium) {
                PanelBackdrop {
                    // The surface runs to the screen edge. Only the last row clears the gesture area.
                    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    content(PaddingValues(top = header.calculateTopPadding(), bottom = bottom + gutter), finish)
                }
            }
        }
    }
    val pane = Modifier.semantics { paneTitle = title }
    if (LocalMiuix.current) {
        GuardOverlayExit(pending != null || !enabled)
        // Only the moving sheet body belongs behind its title. The page may be a
        // SurfaceView, unavailable, or showing private content. Never sample it here.
        overlayBackdrop(sample = false)
        val paper = scheme.surfaceContainerLow
        val source = if (standard && feedbackGlassEnabled() && supportsGlass())
            rememberGlassSource { drawRect(paper) } else null
        val scrolled by remember(scrollOffset) { derivedStateOf { (scrollOffset?.invoke() ?: 0f) > 0.5f } }
        // Preserve the rounded silhouette above a long list. On displays
        // without status insets leave space for the system window affordance.
        val headroom = maxOf(28.dp, WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding() + 6.dp)
        val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
        BottomSheetOverlayLayout(
            show = pending == null, modifier = pane.heightIn(max = (windowHeight - headroom).coerceAtLeast(0.dp)),
            allowDismiss = enabled,
            onDismissRequest = close,
            onDismissFinished = {
                val action = pending
                pending = null
                action?.invoke()
            },
            motion = SheetMotion.Glass, renderInRootScaffold = false,
            sheetMaxWidth = maxWidth, outsideMargin = DpSize.Zero, insideMargin = DpSize(gutter, 0.dp),
            backgroundColor = paper, scrollOffset = scrollOffset, cornerRadius = SheetCorner,
            // In overlay mode MIUIX clips only the background slot. Clip the moving
            // rows and the sampled header together, including during a fling.
            foregroundSurface = { Modifier.squircleClip(SheetCorner, SheetCorner, 0.dp, 0.dp) },
            overlayHeader = source != null,
            bodyModifier = { Modifier.glassSource(source) },
            headerBackground = { _, measuredHeight ->
                if (source != null) SheetHeaderBand(source, paper, scrolled, measuredHeight)
            },
            headerBottomContent = {
                if (standard) SheetTitle(title, source, scrolled && source != null, enabled, close)
            },
            content = body,
        )
    } else {
        val state = rememberModalBottomSheetState(skipPartiallyExpanded = true,
            confirmValueChange = { it != SheetValue.Hidden || canClose })
        LaunchedEffect(pending) {
            val action = pending ?: return@LaunchedEffect
            state.hide()
            if (!state.isVisible) action()
        }
        ModalBottomSheet(
            onDismissRequest = { if (pending == null && canClose) outside() },
            sheetState = state, sheetGesturesEnabled = enabled && pending == null,
            modifier = pane, sheetMaxWidth = maxWidth, containerColor = scheme.surfaceContainerLow,
            contentColor = scheme.onSurface,
            contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top) },
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = gutter)) {
                if (standard) Box(Modifier.fillMaxWidth().padding(bottom = 8.dp), contentAlignment = Alignment.Center) {
                    IconButton(onClick = close, enabled = enabled, modifier = Modifier.align(Alignment.CenterStart)) {
                        Icon(Icons.Outlined.Close, "关闭")
                    }
                    Text(title, Modifier.padding(horizontal = 48.dp).semantics { heading() },
                        style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                }
                body(PaddingValues())
            }
        }
    }
}

private val SheetCorner = 34.dp
private val SheetRamp = ProgressiveBlur.Top.copy(curve = .4f)

/** Apply the MIUIX gradient only to moving rows under the measured title and handle.
 * This band and its close button are independent of the optional navigation lens. */
@Composable
private fun SheetHeaderBand(source: GlassSource, paper: Color, scrolled: Boolean, height: () -> Int) {
    val progress = animateFloatAsState(if (scrolled) 1f else 0f, tween(170), label = "sheet title")
    val visible by remember(progress) { derivedStateOf { progress.value > 0f } }
    if (!visible) return
    val tint = remember(paper) {
        Brush.verticalGradient(0f to paper.copy(alpha = .76f), .45f to paper.copy(alpha = .60f),
            .75f to paper.copy(alpha = .26f), 1f to paper.copy(alpha = 0f))
    }
    Spacer(Modifier.fillMaxWidth().layout { measurable, constraints ->
        val band = (height() + 16.dp.roundToPx()).coerceIn(0, constraints.maxHeight)
        val child = measurable.measure(constraints.copy(minHeight = band, maxHeight = band))
        layout(child.width, child.height) { child.place(0, 0) }
    }.graphicsLayer { alpha = progress.value }
        .progressiveTextureBlur(backdrop = source.layer, shape = RectangleShape,
            blurRadius = 32f, gradient = SheetRamp)
        .drawBehind { drawRect(tint) })
}

/** Keep the entire close target. Share the empty lower half of the 24 dp handle
 * strip with the title row so the title and glyph sit on the same centre line. */
@Composable
private fun SheetTitle(title: String, source: GlassSource?, scrolled: Boolean, enabled: Boolean, close: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val opacity = animateFloatAsState(if (scrolled) 1f else 0f, tween(170), label = "sheet close surface")
    Box(Modifier.fillMaxWidth().layout { measurable, constraints ->
        val child = measurable.measure(constraints)
        val lift = 10.dp.roundToPx().coerceAtMost(child.height)
        layout(child.width, child.height - lift) { child.place(0, -lift) }
    }.padding(bottom = 6.dp), contentAlignment = Alignment.Center) {
        Text(title, Modifier.padding(horizontal = 52.dp).semantics { heading() },
            textAlign = TextAlign.Center, fontSize = MiuixTheme.textStyles.title4.fontSize,
            fontWeight = FontWeight.Medium, color = colors.onSurface, maxLines = 2,
            overflow = TextOverflow.Ellipsis)
        Box(Modifier.align(Alignment.CenterStart).size(48.dp), contentAlignment = Alignment.Center) {
            val visible by remember(opacity) { derivedStateOf { opacity.value > 0f } }
            if (visible) CompositionLocalProvider(LocalGlassSource provides source) {
                val face = Modifier.size(44.dp).graphicsLayer { alpha = opacity.value }
                Spacer(if (LocalLiquidGlass.current && source != null) face.browserGlass(CircleShape, popup = false)
                    else face.background(colors.surfaceContainerLowest, CircleShape))
            }
            // Dialog hosts can inherit the page's foreground (including the white
            // video controls). Use the actual sheet palette in every browsing mode.
            IconButton(onClick = close, enabled = enabled, modifier = Modifier.fillMaxSize(),
                colors = IconButtonDefaults.iconButtonColors(contentColor = colors.onSurface,
                    disabledContentColor = colors.onSurface.copy(alpha = .38f))) {
                Icon(Icons.Outlined.Close, "关闭", Modifier.size(28.dp))
            }
        }
    }
}
