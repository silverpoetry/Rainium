package silverpoetry.rainium.design

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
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
    if (LocalGlassHeader.current) GlassIconButton(onClick = onClick, content = content)
    else IconButton(onClick = onClick, content = content)
}

/** The parent owns safe drawing and IME padding. The title consumes scroll
 * from the visible list, never a second scroll view around that list. */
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
    BoxWithConstraints(modifier.fillMaxSize()) {
        val large = expand && maxWidth >= 326.dp && maxHeight >= 490.dp &&
            LocalDensity.current.fontScale <= 1.36f
        val behavior = if (miuix && large && collapseOnScroll) MiuixScrollBehavior() else null
        val frame = Modifier.fillMaxSize().then(if (behavior == null) Modifier else
            Modifier.nestedScroll(behavior.nestedScrollConnection))
        if (scrollState != null && glassEnabled && supportsGlass()) {
            val source = rememberGlassSource()
            // The bar measures its own height. Keep the top inset inside the
            // scrollable content so only this pane moves under the blur band.
            Scaffold(modifier = frame, containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSurface,
                contentWindowInsets = WindowInsets(0),
                topBar = {
                    CompositionLocalProvider(LocalGlassHeader provides true) {
                        GlassTopAppBar(
                            title = title, expandable = large, scrollBehavior = behavior,
                            defaultWindowInsetsPadding = false,
                            backdrop = source.layer, progressiveBlur = true,
                            isContentScrolled = scrollState.canScrollBackward,
                            navigationIcon = { navigation?.invoke() }, actions = { actions?.invoke() },
                        )
                    }
                }
            ) { inset ->
                Column(Modifier.fillMaxSize().glassSource(source).browserVerticalScroll(scrollState).padding(inset),
                    horizontalAlignment = Alignment.CenterHorizontally, content = content)
            }
            return@BoxWithConstraints
        }
        Column(
            frame,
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
