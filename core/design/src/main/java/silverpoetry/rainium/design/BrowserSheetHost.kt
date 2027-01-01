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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.design.liquid.liquidSurface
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
        BottomSheetOverlayLayout(
            show = pending == null, modifier = pane, allowDismiss = enabled,
            onDismissRequest = close,
            onDismissFinished = {
                val action = pending
                pending = null
                action?.invoke()
            },
            motion = SheetMotion.Glass, renderInRootScaffold = false,
            sheetMaxWidth = maxWidth, outsideMargin = DpSize.Zero, insideMargin = DpSize(gutter, 0.dp),
            backgroundColor = paper, scrollOffset = scrollOffset,
            overlayHeader = source != null,
            bodyModifier = { Modifier.glassSource(source) },
            headerBackground = { _, measuredHeight ->
                // The same band as the library and settings pages, measured together
                // with the handle. With blur off the native layout pins a solid header.
                if (source != null) LiquidHeader(source, paper, scrolled) {
                    Spacer(Modifier.fillMaxWidth().height(with(LocalDensity.current) { measuredHeight().toDp() }))
                }
            },
            headerBottomContent = {
                if (standard) SheetTitle(title, source, scrolled, enabled, close)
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

/** Reserve both sides so a long site or extension name never runs under the close target.
 * The glyph stays mounted and tappable while just the material fades in and out. */
@Composable
private fun SheetTitle(title: String, source: GlassSource?, scrolled: Boolean, enabled: Boolean, close: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val opacity = animateFloatAsState(if (scrolled) 1f else 0f, tween(170), label = "sheet close surface")
    val elevated by remember(opacity) { derivedStateOf { opacity.value > 0f } }
    Box(Modifier.fillMaxWidth().padding(bottom = 8.dp), contentAlignment = Alignment.Center) {
        Text(title, Modifier.padding(horizontal = 52.dp).semantics { heading() },
            textAlign = TextAlign.Center, fontSize = MiuixTheme.textStyles.title4.fontSize,
            fontWeight = FontWeight.Medium, color = colors.onSurface, maxLines = 2,
            overflow = TextOverflow.Ellipsis)
        Box(Modifier.align(Alignment.CenterStart).size(48.dp), contentAlignment = Alignment.Center) {
            if (elevated) {
                val surface = Modifier.size(44.dp).graphicsLayer { alpha = opacity.value }
                Spacer(if (source != null) surface.liquidSurface(source.layer)
                    else surface.background(colors.surfaceContainerLowest, CircleShape))
            }
            IconButton(onClick = close, enabled = enabled, modifier = Modifier.fillMaxSize()) {
                Icon(Icons.Outlined.Close, "关闭", Modifier.size(26.dp))
            }
        }
    }
}
