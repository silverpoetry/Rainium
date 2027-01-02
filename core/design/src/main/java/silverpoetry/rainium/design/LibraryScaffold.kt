package silverpoetry.rainium.design

import androidx.compose.material3.Scaffold
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** One measured header per pane. The title field changes height, while the
 * category row and its lazy items keep their parent, focus and scroll owner. */
@Composable
fun LibraryScaffold(
    title: String, selection: String?, editing: Boolean, isContentScrolled: () -> Boolean,
    navigation: @Composable (Boolean) -> Unit,
    actions: @Composable RowScope.(Boolean) -> Unit,
    search: @Composable () -> Unit,
    filters: (@Composable () -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    val selecting = selection != null
    val startCollapsed = remember { isContentScrolled() }
    val state = rememberTopAppBarState(
        initialHeightOffsetLimit = -1f,
        initialHeightOffset = if (startCollapsed) -1f else 0f,
    )
    val canCollapse by rememberUpdatedState(!selecting && !editing)
    val behavior = MiuixScrollBehavior(state = state, canScroll = { canCollapse })
    val collapsed by remember(state) { derivedStateOf { state.collapsedFraction >= .75f } }
    val hidden by remember(state) { derivedStateOf { state.collapsedFraction >= 1f } }
    val compact = selecting || (collapsed && !editing)
    val expansion = animateFloatAsState(if (selecting) 0f else 1f, tween(200), label = "libraryHeader")
    // Selection locks the title but still allows scrolling the results.
    // Reconcile on exit, even if the body moved without a nested scroll.
    LaunchedEffect(editing, selecting) {
        if (editing) state.heightOffset = 0f
        else if (!selecting && isContentScrolled()) state.heightOffset = state.heightOffsetLimit
    }

    val miuix = LocalMiuix.current
    val colors = MaterialTheme.colorScheme
    val label = selection ?: if (compact) title else ""
    Scaffold(
        modifier = Modifier.fillMaxSize(), containerColor = Color.Transparent,
        contentColor = colors.onSurface, contentWindowInsets = WindowInsets(0),
        topBar = {
            Column(Modifier.fillMaxWidth()) {
                if (miuix) {
                    SmallTopAppBar(title = label, color = Color.Transparent, titleColor = colors.onSurface,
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
                // Report only the visible height. Never translate a full-height
                // viewport below the dock, or move filters between subcompositions.
                Column(Modifier.fillMaxWidth().clipToBounds().layout { measurable, constraints ->
                    val heading = measurable.measure(constraints)
                    val offset = if (editing) 0f else state.heightOffset
                    val visible = ((heading.height + offset).coerceIn(0f, heading.height.toFloat()) *
                        expansion.value).roundToInt()
                    layout(heading.width, visible) {
                        if (visible > 0) heading.placeRelative(0, visible - heading.height)
                    }
                }.onSizeChanged {
                    val fraction = state.collapsedFraction
                    state.heightOffsetLimit = -it.height.coerceAtLeast(1).toFloat()
                    state.heightOffset = fraction * state.heightOffsetLimit
                }.then(if (selecting || (hidden && !editing)) Modifier.clearAndSetSemantics { } else Modifier)) {
                    if (miuix || !editing) {
                        Text(title, Modifier.padding(start = 28.dp, top = 10.dp, bottom = 16.dp),
                            style = if (miuix) MiuixTheme.textStyles.title1 else MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.Normal, maxLines = 1)
                    }
                    search()
                }
                filters?.invoke()
            }
        },
    ) { inset ->
        // Only the vertical results can collapse the heading. Horizontal chip
        // motion and the text field's bring-into-view requests stay independent.
        // Keep the list origin fixed through selection as well. Swapping
        // viewport padding for item padding animates rows across the title.
        val frame = if (miuix) Modifier else Modifier.padding(inset).clipToBounds()
        Box(Modifier.fillMaxSize().then(frame).nestedScroll(behavior.nestedScrollConnection)) {
            if (miuix) {
                HeaderFade(colors.background, inset, compact, collapseProgress = {
                    if (editing) 0f else 1f - (1f - state.collapsedFraction) * expansion.value
                }) { content(inset) }
            } else content(PaddingValues())
        }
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
                style = toolbarStyle(), material = toolbarMaterial(), content = searchIcon)
        },
    )
}
