package silverpoetry.rainium.design

import androidx.compose.foundation.layout.*
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior

@Composable
fun Modifier.preferenceBarControl(): Modifier =
    if (LocalHeaderRaised.current) headerControl() else this

@Composable
fun PreferenceBarButton(onClick: () -> Unit, enabled: Boolean = true, content: @Composable () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.preferenceBarControl(), content = content)
}

/** The page and its animated parent cover the window. Only their interactive
 * contents consume insets. The fade starts at the physical window edge. */
@Composable
fun PreferenceScaffold(
    title: String, modifier: Modifier = Modifier,
    expand: Boolean = true,
    collapseOnScroll: Boolean = true,
    isContentScrolled: () -> Boolean,
    paper: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    navigation: (@Composable () -> Unit)?,
    actions: (@Composable () -> Unit)? = null,
    materialBar: @Composable () -> Unit,
    pinnedContent: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val miuix = LocalMiuix.current
    val scrolled = isContentScrolled()
    val currentScroll by rememberUpdatedState(isContentScrolled)
    val safe = WindowInsets.safeDrawing
    // A scroll viewport must reach the bottom of the window. Reserve space
    // inside its last item instead, including the IME when it is visible.
    val bottom = safe.only(WindowInsetsSides.Bottom)
    BoxWithConstraints(modifier.fillMaxSize().windowInsetsPadding(safe.only(WindowInsetsSides.Horizontal))) {
        val density = LocalDensity.current
        val usable = maxHeight - with(density) { safe.getTop(this).toDp() }
        val large = expand && maxWidth >= 326.dp && usable >= 490.dp && density.fontScale <= 1.36f
        val behavior = if (miuix && large && collapseOnScroll) MiuixScrollBehavior(
            canScroll = { !currentScroll() },
        ) else null
        if (behavior != null) {
            // Saving a list position, changing the style and leaving a child page
            // can recreate the bar without any nested-scroll callbacks. A scrolled
            // list always owns the collapsed title, even on a short return fling.
            val header = behavior.state
            LaunchedEffect(header) {
                snapshotFlow {
                    val limit = header.heightOffsetLimit
                    if (currentScroll() && limit < 0f && limit > -Float.MAX_VALUE &&
                        header.heightOffset > limit) limit else null
                }.collect { limit -> if (limit != null) header.heightOffset = limit }
            }
        }
        val frame = Modifier.fillMaxSize().then(if (behavior == null) Modifier else
            Modifier.nestedScroll(behavior.nestedScrollConnection))
        if (miuix) {
            Scaffold(
                modifier = frame, containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSurface,
                contentWindowInsets = bottom,
                topBar = {
                    CompositionLocalProvider(LocalHeaderRaised provides scrolled) {
                        GlassTopAppBar(
                            title = title, expandable = large, scrollBehavior = behavior,
                            defaultWindowInsetsPadding = true,
                            backdrop = null, backgroundAlpha = { 0f },
                            isContentScrolled = scrolled,
                            navigationIcon = { navigation?.invoke() }, actions = { actions?.invoke() },
                            bottomContent = pinnedContent,
                        )
                    }
                },
            ) { inset ->
                val progress = behavior?.let { { it.state.collapsedFraction } }
                HeaderFade(paper, inset, scrolled, progress) { content(inset) }
            }
        } else {
            Column(frame.windowInsetsPadding(safe.only(WindowInsetsSides.Top)),
                horizontalAlignment = Alignment.CenterHorizontally) {
                materialBar()
                pinnedContent()
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.TopCenter) {
                    content(bottom.asPaddingValues())
                }
            }
        }
    }
}

/** Align group labels and option text across navigation and feature screens. */
val preferenceGutter @Composable get() = if (LocalMiuix.current) 12.dp else 16.dp
