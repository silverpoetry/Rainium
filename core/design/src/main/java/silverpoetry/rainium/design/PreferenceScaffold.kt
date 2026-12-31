package silverpoetry.rainium.design

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.TopAppBar

private val LocalGlassHeader = staticCompositionLocalOf { false }

@Composable
fun PreferenceBarButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    if (LocalGlassHeader.current && LocalLiquidGlass.current && LocalGlassSource.current != null) {
        FloatingIcon(onClick, Modifier.size(44.dp), content = content)
    } else if (LocalGlassHeader.current) GlassIconButton(onClick = onClick, content = content)
    else IconButton(onClick = onClick, content = content)
}

/** The page and its animated parent cover the window. Only their interactive
 * contents consume insets. The glass band starts at the physical window edge. */
@Composable
fun PreferenceScaffold(
    title: String, modifier: Modifier = Modifier,
    expand: Boolean = true,
    collapseOnScroll: Boolean = true,
    // Only the simple column variant delegates scrolling here. Lazy lists own their viewport.
    scrollState: ScrollState? = null,
    glassEnabled: Boolean = false,
    navigation: (@Composable () -> Unit)?,
    actions: (@Composable () -> Unit)? = null,
    materialBar: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val miuix = LocalMiuix.current
    val safe = WindowInsets.safeDrawing
    BoxWithConstraints(modifier.fillMaxSize().windowInsetsPadding(
        safe.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
        val density = LocalDensity.current
        val usable = maxHeight - with(density) { safe.getTop(this).toDp() }
        val large = expand && maxWidth >= 326.dp && usable >= 490.dp && density.fontScale <= 1.36f
        val behavior = if (miuix && large && collapseOnScroll) MiuixScrollBehavior(
            canScroll = { scrollState == null || !scrollState.canScrollBackward },
        ) else null
        if (behavior != null && scrollState != null) {
            // Saving a list position, changing the style and leaving a child page
            // can recreate the bar without any nested-scroll callbacks. A scrolled
            // list always owns the collapsed title, even on a short return fling.
            val header = behavior.state
            LaunchedEffect(header, scrollState) {
                snapshotFlow {
                    val limit = header.heightOffsetLimit
                    if (scrollState.canScrollBackward && limit < 0f && limit > -Float.MAX_VALUE &&
                        header.heightOffset > limit) limit else null
                }.collect { limit -> if (limit != null) header.heightOffset = limit }
            }
        }
        val frame = Modifier.fillMaxSize().then(if (behavior == null) Modifier else
            Modifier.nestedScroll(behavior.nestedScrollConnection))
        if (scrollState != null && glassEnabled && supportsGlass()) {
            val liquid = LocalLiquidGlass.current
            val paper = MaterialTheme.colorScheme.surfaceContainerLow
            val buttons = if (liquid || navigation != null || actions != null) {
                rememberLayerBackdrop(backgroundColor = paper)
            } else null
            val fade = remember(paper) {
                Brush.verticalGradient(
                    0f to paper,
                    .45f to paper.copy(alpha = .96f),
                    .60f to paper.copy(alpha = .92f),
                    .70f to paper.copy(alpha = .84f),
                    .80f to paper.copy(alpha = .64f),
                    1f to paper.copy(alpha = 0f),
                )
            }
            Scaffold(modifier = frame, containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSurface,
                contentWindowInsets = WindowInsets(0),
                topBar = {
                    val source = if (liquid && buttons != null) remember(buttons) { GlassSource(buttons) } else null
                    val scrolled = scrollState.canScrollBackward
                    CompositionLocalProvider(LocalGlassHeader provides true, LocalGlassSource provides source) {
                        LiquidHeader(source, paper, scrolled) {
                            GlassTopAppBar(
                                title = title, expandable = large, scrollBehavior = behavior,
                                defaultWindowInsetsPadding = true,
                                backdrop = buttons, backgroundAlpha = { if (liquid) 0f else 1f },
                                bandBrush = fade, bandOverhang = 22.dp,
                                isContentScrolled = scrolled,
                                navigationIcon = { navigation?.invoke() }, actions = { actions?.invoke() },
                            )
                        }
                    }
                }
            ) { inset ->
                val capture = if (buttons == null) Modifier else Modifier.layerBackdrop(buttons)
                Column(Modifier.fillMaxSize().then(capture).browserVerticalScroll(scrollState).padding(inset),
                    horizontalAlignment = Alignment.CenterHorizontally, content = content)
            }
            return@BoxWithConstraints
        }
        Column(
            frame.windowInsetsPadding(safe.only(WindowInsetsSides.Top)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (miuix) {
                val colors = MaterialTheme.colorScheme
                TopAppBar(
                    title = title, largeTitle = title, expandable = large,
                    color = colors.surfaceContainerLow, titleColor = colors.onSurface,
                    largeTitleColor = colors.onSurface, defaultWindowInsetsPadding = false,
                    navigationIcon = { navigation?.invoke() }, actions = { actions?.invoke() },
                    scrollBehavior = behavior,
                    titlePadding = 28.dp, navigationIconPadding = 12.dp, actionIconPadding = 12.dp,
                )
            } else materialBar()
            if (scrollState == null) content()
            else Column(Modifier.fillMaxWidth().weight(1f).browserVerticalScroll(scrollState),
                horizontalAlignment = Alignment.CenterHorizontally, content = content)
        }
    }
}

/** Align group labels and option text across navigation and feature screens. */
val preferenceGutter @Composable get() = if (LocalMiuix.current) 12.dp else 16.dp
