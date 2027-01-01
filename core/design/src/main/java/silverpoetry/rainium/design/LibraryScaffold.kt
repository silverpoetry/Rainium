package silverpoetry.rainium.design

import androidx.compose.material3.Scaffold
import androidx.compose.ui.graphics.Color
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import silverpoetry.rainium.design.liquid.IosLiquidGlassNavigationBar
import silverpoetry.rainium.design.liquid.LiquidTab
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material3.MaterialTheme
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The list extends under the floating controls, while the first row keeps its original position. */
val LocalLibraryOverlap = staticCompositionLocalOf { 0.dp }

/** One nested scroll connection per page. The field and large title move together.
 * The pinned toolbar never takes ownership of the collapsible state's range. */
@Composable
fun LibraryScaffold(
    title: String, selection: String?, editing: Boolean, startCollapsed: Boolean,
    navigation: @Composable (Boolean) -> Unit,
    actions: @Composable RowScope.(Boolean) -> Unit,
    search: @Composable () -> Unit,
    filters: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val selecting = selection != null
    val state = rememberTopAppBarState(
        initialHeightOffsetLimit = -1f,
        initialHeightOffset = if (startCollapsed) -1f else 0f,
    )
    val behavior = MiuixScrollBehavior(state = state, canScroll = { !selecting })
    val collapsed by remember { derivedStateOf { state.collapsedFraction >= .75f } }
    val hidden by remember { derivedStateOf { state.collapsedFraction >= 1f } }
    val compact = selecting || collapsed
    val expansion = animateFloatAsState(if (selecting) 0f else 1f, tween(200), label = "libraryHeader")
    LaunchedEffect(editing) { if (editing) state.heightOffset = 0f }

    val miuix = LocalMiuix.current
    val colors = MaterialTheme.colorScheme
    val label = selection ?: if (collapsed) title else ""
    val glass = miuix && !selecting && feedbackGlassEnabled() && supportsGlass()
    // Once pinned, filters are foreground controls. Keep the same composition
    // and horizontal scroll state when transferring them out of the blur source.
    val currentFilters by rememberUpdatedState(filters)
    val filterRow = remember { movableContentOf { currentFilters?.invoke() } }
    val pinned = glass && hidden && filters != null
    val rows: @Composable (Modifier) -> Unit = { viewport ->
        // Both children have constant constraints throughout a drag. Only placement
        // changes, including while entering selection. Never resize the sibling page.
        Layout(modifier = viewport, content = {
            Column(Modifier.fillMaxWidth().onSizeChanged {
                val fraction = state.collapsedFraction
                state.heightOffsetLimit = -it.height.toFloat()
                state.heightOffset = fraction * state.heightOffsetLimit
            }.then(if (selecting || hidden) Modifier.clearAndSetSemantics { } else Modifier)) {
                if (miuix || !editing) {
                    Text(title, Modifier.padding(start = 28.dp, top = 10.dp, bottom = 16.dp),
                        style = if (miuix) MiuixTheme.textStyles.title1 else MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Normal, maxLines = 1)
                }
                search()
            }
            Column(Modifier.fillMaxSize()) {
                if (!pinned && filters != null) filterRow()
                content()
            }
        }) { children, constraints ->
            val heading = children[0].measure(constraints.copy(minHeight = 0))
            val body = children[1].measure(constraints)
            layout(constraints.maxWidth, constraints.maxHeight) {
                val visible = ((heading.height + state.heightOffset).coerceIn(0f, heading.height.toFloat()) *
                    expansion.value).roundToInt()
                if (visible > 0) heading.placeRelativeWithLayer(0, visible - heading.height)
                body.placeRelativeWithLayer(0, visible)
            }
        }
    }
    if (glass) {
        val source = if (LocalLiquidGlass.current) rememberGlassSource { drawRect(colors.background) } else null
        Scaffold(
            modifier = Modifier.fillMaxSize().nestedScroll(behavior.nestedScrollConnection),
            containerColor = Color.Transparent, contentColor = colors.onSurface, contentWindowInsets = WindowInsets(0),
            topBar = {
                CompositionLocalProvider(LocalGlassSource provides source) {
                    ScrollHeader(colors.background, hidden) {
                        GlassTopAppBar(
                            title = label, isContentScrolled = collapsed, expandable = false,
                            backdrop = source?.layer, backgroundAlpha = { 0f },
                            bottomContent = { if (pinned) filterRow() },
                            navigationIcon = { navigation(compact) },
                            actions = { Row(horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically) { actions(compact) } },
                        )
                    }
                }
            },
        ) { padding ->
            val top = padding.calculateTopPadding()
            CompositionLocalProvider(LocalLibraryOverlap provides top) {
                val clip = if (hidden) Modifier else Modifier.clipToBounds()
                rows(Modifier.fillMaxSize().glassSource(source).padding(top = top).then(clip))
            }
        }
        return
    }
    Column(Modifier.fillMaxSize().nestedScroll(behavior.nestedScrollConnection)) {
        if (miuix) {
            SmallTopAppBar(title = label, color = colors.background, titleColor = colors.onSurface,
                defaultWindowInsetsPadding = true, navigationIconPadding = 12.dp, actionIconPadding = 12.dp,
                navigationIcon = { navigation(compact) },
                actions = { Row(horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically) { actions(compact) } })
        } else {
            Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                .padding(horizontal = 4.dp).heightIn(min = 52.dp),
                verticalAlignment = Alignment.CenterVertically) {
                navigation(false)
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(label, style = MaterialTheme.typography.titleLarge)
                }
                actions(false)
            }
        }

        rows(Modifier.fillMaxWidth().weight(1f).clipToBounds())
    }
}

/** This bar owns the indicator springs and drag interaction. The caller owns
 * the pager, safe insets and the command that actually commits a destination. */
@Composable
fun LibraryGlassBar(
    history: Boolean, onSwitch: (Boolean) -> Unit, onSearch: () -> Unit,
    modifier: Modifier = Modifier, searchIcon: @Composable () -> Unit,
) {
    val backdrop = LocalGlassSource.current?.layer
    if (LocalLiquidGlass.current && backdrop != null) {
        val tabs = remember {
            listOf(LiquidTab("书签", Icons.Filled.Bookmarks), LiquidTab("历史", Icons.Filled.WatchLater))
        }
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            IosLiquidGlassNavigationBar(tabs, if (history) 1 else 0, { onSwitch(it == 1) }, backdrop,
                modifier = Modifier.weight(1f))
            FloatingIcon(onSearch, modifier = Modifier.size(60.dp), content = searchIcon)
        }
        return
    }
    val items = remember {
        listOf(
            GlassNavigationItem(Icons.Filled.Bookmarks, "书签"),
            GlassNavigationItem(Icons.Filled.WatchLater, "历史", contentDescription = "历史记录"),
        )
    }
    GlassNavigationBar(
        items = items, selectedIndex = if (history) 1 else 0,
        onSelect = { onSwitch(it == 1) }, modifier = modifier,
        backdrop = backdrop, defaultWindowInsetsPadding = false,
        style = toolbarStyle(), material = toolbarMaterial(),
        trailingAction = {
            GlassIconButton(onClick = onSearch, backdrop = backdrop,
                size = GlassNavigationBarDefaults.Height,
                material = toolbarMaterial(), content = searchIcon)
        },
    )
}
