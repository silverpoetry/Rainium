package silverpoetry.rainium.window

import silverpoetry.rainium.design.PageFeedback
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Deselect
import silverpoetry.rainium.design.R as Glyphs
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.offset
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import silverpoetry.rainium.browser.BrowserCommand
import silverpoetry.rainium.browser.BrowserOption
import silverpoetry.rainium.design.*

private val LibraryBarHeight = 56.dp
private val LibraryBarSpace = LibraryBarHeight + 20.dp

/** Transient state belongs to this presentation, never to the history return entry. */
@Stable
internal class LibraryInteraction {
    val selecting = mutableStateOf(false)
    var editing by mutableStateOf(false)
    val feedback = PageFeedback()

    fun closeSearch(pane: LibraryPane) {
        editing = false
        pane.search("")
    }
}

/** A cancelled drag can still settle on the other page. Keep the current
 * command until the pager really lands, including after a cancelled long drag. */
@Composable
private fun PagerState.committedHistory(selected: Boolean): Boolean {
    val current by rememberUpdatedState(if (selected) 1 else 0)
    var rollback by remember(this) { mutableStateOf<Int?>(null) }
    LaunchedEffect(this) {
        var drag: DragInteraction.Start? = null
        var origin = 0
        interactionSource.interactions.collect { event ->
            when (event) {
                is DragInteraction.Start -> {
                    drag = event
                    origin = current
                    rollback = null
                }
                is DragInteraction.Stop -> if (event.start == drag) drag = null
                is DragInteraction.Cancel -> if (event.start == drag) {
                    drag = null
                    rollback = origin
                }
            }
        }
    }
    LaunchedEffect(this, rollback) {
        val target = rollback ?: return@LaunchedEffect
        try {
            animateScrollToPage(target, animationSpec = BrowserMotion.step())
        } finally {
            if (rollback == target) rollback = null
        }
    }
    val landed by remember(this) {
        derivedStateOf {
            if (rollback != null || isScrollInProgress || settledPage != currentPage ||
                kotlin.math.abs(currentPageOffsetFraction) * layoutInfo.pageSize > .5f) null
            else settledPage == 1
        }
    }
    return landed ?: selected
}

@Composable
internal fun LibraryPager(actions: BrowserActions, selectedHistory: Boolean, both: Boolean,
    page: @Composable (Boolean, LibraryInteraction) -> Unit) = key(both) {
    val focusManager = LocalFocusManager.current
    val pager = rememberPagerState(initialPage = if (both && selectedHistory) 1 else 0) { if (both) 2 else 1 }
    val scope = rememberCoroutineScope()
    val pages = remember { List(2) { LibraryInteraction() } }
    val history = if (both) pager.committedHistory(selectedHistory) else selectedHistory
    val indicator = remember(pager) { LibraryIndicator() }
    val ui = pages[if (history) 1 else 0]
    val pane = if (history) actions.library.visits else actions.library.books
    val selecting = ui.selecting.value
    val searching = ui.editing || pane.query.isNotEmpty()
    val colors = MaterialTheme.colorScheme
    val paper = collectionPaper()
    val source = if (!selecting && actions.options[BrowserOption.DOCK_BLUR] && supportsGlass())
        rememberGlassSource() else null

    // Commit once at rest. Cancelled swipes and a destination already closing cannot reopen a panel.
    LaunchedEffect(history) {
        val old = if (history) BrowserCommand.BOOKMARKS else BrowserCommand.HISTORY
        if (both && actions.panel == old) {
            pages[if (history) 0 else 1].editing = false
            if (!actions.run(if (history) BrowserCommand.HISTORY else BrowserCommand.BOOKMARKS)) {
                pager.scrollToPage(if (history) 0 else 1)
            }
        }
    }
    // The pager paints the opaque surface inside the glass source. Avoid a
    // second full-window fill beneath it while retaining Surface input handling.
    Surface(Modifier.fillMaxSize(), color = Color.Transparent, contentColor = colors.onSurface) {
        Box(Modifier.fillMaxSize()) {
            val liquid = LocalLiquidGlass.current && source != null
            val edgeSource = if (liquid) rememberGlassSource() else null
            // The rail, raised thumb and search button all sit ABOVE the
            // softened page edge. Never refract a raw duplicate of the list.
            Box(Modifier.fillMaxSize().glassSource(source)) {
                // The pager clips at the window edge. Limit only the reading column in each page.
                // Keep the one sibling across swipes so a drag never rebuilds its list and subscriptions.
                HorizontalPager(pager, Modifier.fillMaxSize().scrollSemantics(pager).glassSource(edgeSource).background(paper),
                    beyondViewportPageCount = if (both) 1 else 0,
                    userScrollEnabled = both && !selecting) { index ->
                    val past = if (both) index == 1 else selectedHistory
                    // Keep both pages warm. Only the committed destination owns reading order.
                    // A cancelled drag never hands its controls to the other page.
                    val exposure = if (past == history) Modifier else Modifier.clearAndSetSemantics {}
                    Box(Modifier.fillMaxSize().then(exposure).windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                    ), contentAlignment = Alignment.TopCenter) {
                        Box(Modifier.widthIn(max = 820.dp).fillMaxSize()) {
                            page(past, pages[if (past) 1 else 0])
                        }
                    }
                }
                if (!selecting) {
                    val bottomInset = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()
                    val band = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height((if (liquid) 108.dp else 100.dp) + bottomInset)
                    if (edgeSource != null) {
                        LiquidEdge(edgeSource, paper, band, bottom = true)
                    } else {
                        val fade = remember(paper) {
                            Brush.verticalGradient(listOf(paper.copy(alpha = 0f),
                                paper.copy(alpha = .65f), paper.copy(alpha = .94f)))
                        }
                        Spacer(band.background(fade))
                    }
                }
            }
            if (!selecting) {
                CompositionLocalProvider(LocalGlassSource provides source) {
                    val safe = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                    // The lens lifts past its track, even in a window without a gesture inset.
                    val bar = Modifier.align(Alignment.BottomCenter)
                        .windowInsetsPadding(if (liquid) safe.union(WindowInsets(bottom = 12.dp)) else safe)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .widthIn(max = if (liquid) 256.dp else 240.dp).fillMaxWidth()
                    // MIUIX settles against selectedIndex as soon as onSelect returns.
                    // Publish the tap now; search, focus and semantics stay with the landed pane.
                    // Select on the pager's midpoint change. A bar tap leads its animation.
                    // Data, focus and back handling remain bound to the committed page.
                    val nearest = pager.currentPage == 1
                    val selected = indicator.selected(nearest)
                    val switch: (Boolean) -> Unit = { past ->
                        if (both) indicator.request(nearest, past)?.let { request ->
                            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                try {
                                    pager.animateScrollToPage(if (past) 1 else 0, animationSpec = BrowserMotion.step())
                                } finally {
                                    indicator.finish(request)
                                }
                            }
                        }
                    }
                    val search: () -> Unit = {
                        if (searching) {
                            focusManager.clearFocus()
                            ui.closeSearch(pane)
                        } else ui.editing = true
                    }
                    val glyph: @Composable () -> Unit = {
                        Icon(painterResource(if (searching) R.drawable.ic_close else Glyphs.drawable.ic_search),
                            if (searching) "关闭搜索" else "搜索", Modifier.size(29.dp), tint = colors.onSurface)
                    }
                    if (both && LocalMiuix.current && android.os.Build.VERSION.SDK_INT >= 33) {
                        LibraryGlassBar(selected, switch, search, bar, glyph)
                    } else {
                        Row(bar, horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically) {
                            if (both) Box(Modifier.weight(1f)) {
                                LibraryDestinations(selected, switch)
                            }
                            FloatingSurface(Modifier.size(LibraryBarHeight), colors.surface) {
                                Box(Modifier.fillMaxSize().clip(CircleShape).clickable(role = Role.Button, onClick = search),
                                    contentAlignment = Alignment.Center) { glyph() }
                            }
                        }
                    }
                    ui.feedback.Notice(Modifier.align(Alignment.BottomCenter).safeDrawingPadding()
                        .padding(horizontal = 16.dp).padding(bottom = LibraryBarSpace))
                }
            }
        }
    }
}

@Composable
internal fun CollectionPage(
    history: Boolean, actions: BrowserActions, ui: LibraryInteraction, dismiss: () -> Unit,
    selection: String?, header: @Composable RowScope.(Boolean) -> Unit,
    selectionActions: @Composable RowScope.() -> Unit,
    filters: (@Composable () -> Unit)? = null,
    content: @Composable (Dp) -> Unit,
) {
    val pane = if (history) actions.library.visits else actions.library.books
    val active = actions.panel == (if (history) BrowserCommand.HISTORY else BrowserCommand.BOOKMARKS)
    val selecting = selection != null
    val searching = !selecting && (ui.editing || pane.query.isNotEmpty())
    val focusManager = LocalFocusManager.current
    LaunchedEffect(selecting) {
        if (selecting) {
            focusManager.clearFocus()
            ui.editing = false
        }
    }
    fun back() = if (searching) {
        focusManager.clearFocus()
        ui.closeSearch(pane)
    } else dismiss()
    BackHandler(enabled = active, onBack = ::back)

    val title = if (history) "历史记录" else "书签"
    val miuix = LocalMiuix.current
    val restored = remember(pane) {
        pane.position.firstVisibleItemIndex > 0 || pane.position.firstVisibleItemScrollOffset > 0
    }
    val focus = remember { FocusRequester() }
    var fieldFocused by remember { mutableStateOf(false) }
    LaunchedEffect(active, fieldFocused) {
        if (fieldFocused && active) {
            pane.position.interactionSource.interactions.collect {
                if (it is DragInteraction.Start) {
                    focusManager.clearFocus()
                    ui.editing = false
                }
            }
        }
    }
    val selectionSource = if (selecting && active && actions.options[BrowserOption.DOCK_BLUR] && supportsGlass())
        rememberGlassSource() else null
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().glassSource(selectionSource)) {
            LibraryScaffold(title, selection, editing = ui.editing && active, startCollapsed = restored, filters = filters,
                navigation = { compact ->
                    NamedIconButton(if (selecting) "取消选择" else "返回", ::back, Modifier.libraryControl(compact)) {
                        Icon(painterResource(if (selecting) R.drawable.ic_close else Glyphs.drawable.ic_back), null)
                    }
                }, actions = header, search = {
                    if (miuix || searching) {
                        LibrarySearch(pane.query, if (history) "搜索历史记录" else "搜索书签",
                            Modifier.padding(horizontal = preferenceGutter).padding(top = 6.dp, bottom = 6.dp)
                                .onFocusChanged { fieldFocused = it.hasFocus }.focusRequester(focus),
                            requestEditing = ui.editing && active && !selecting, change = pane::search)
                        LaunchedEffect(ui.editing, active) {
                            if (ui.editing && active && !selecting) focus.requestFocus()
                        }
                    }
                }) {
                val lift = LocalLiquidGlass.current && LocalMiuix.current && !selecting && supportsGlass()
                content(if (lift) 94.dp else LibraryBarSpace)
            }
        }
        if (selecting) {
            val bar = Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = 6.dp)
                .widthIn(max = 300.dp).fillMaxWidth()
            CompositionLocalProvider(LocalGlassSource provides selectionSource) {
                FloatingSurface(bar, MaterialTheme.colorScheme.surface) {
                    Row(Modifier.fillMaxWidth().heightIn(min = LibraryBarHeight),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically, content = selectionActions)
                }
            }
        }
    }
}

@Composable
internal fun Modifier.libraryControl(compact: Boolean): Modifier {
    if (!compact || !LocalMiuix.current) return this
    return headerControl()
}

@Composable
internal fun LibrarySelectAll(enabled: Boolean, all: Boolean, onClick: () -> Unit) {
    NamedIconButton(if (all) "取消全选当前列表" else "全选当前列表",
        onClick, Modifier.libraryControl(true), enabled = enabled) {
        Icon(if (all) Icons.Outlined.Deselect else Icons.Outlined.Checklist, null)
    }
}

@Composable
internal fun LibraryCheck(checked: Boolean) {
    // The row owns the single toggle target, including the check itself.
    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
        BrowserCheckbox(checked, null)
    }
}

@Composable
internal fun LibraryCaption(title: String, detail: String, modifier: Modifier, time: String? = null) {
    Column(modifier) {
        LibraryTitle(title)
        val style = MaterialTheme.typography.bodySmall
        val color = MaterialTheme.colorScheme.onSurfaceVariant
        if (time == null || detail.isEmpty()) {
            Text(time ?: detail, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else Row {
            // Reserve the timestamp even when a host name is long.
            Text(detail, Modifier.weight(1f, fill = false), style = style, color = color,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("  ·  $time", style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun LibraryTitle(text: String) {
    val miuix = LocalMiuix.current
    Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis,
        style = if (miuix) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
        fontWeight = if (miuix) FontWeight.Medium else null)
}

private val listRadius = 18.dp
private val listShape = RoundedCornerShape(listRadius)

/** Extend the scroll viewport behind the pinned pills and return the same space
 * as content padding. The first row, scroll anchor and bottom inset stay put. */
@Composable
internal fun LibraryRows(
    state: LazyListState, dockSpace: Dp, topSpace: Dp = 0.dp, underCategories: Boolean = false, grouped: Boolean = false,
    content: LazyListScope.() -> Unit,
) {
    val miuix = LocalMiuix.current
    // The glass bar already measured its entire pinned filter row.
    val bar = LocalLibraryOverlap.current
    val overlap = if (miuix && underCategories && bar == 0.dp) 40.dp else bar
    val surface = if (miuix) Modifier.librarySurface(state, overlap, grouped) else Modifier
    LazyColumn(Modifier.fillMaxWidth().scrollSemantics(state).then(surface), state = state,
        contentPadding = PaddingValues(top = topSpace + overlap, bottom = dockSpace + 8.dp),
        content = content)
}

@Composable
private fun Modifier.librarySurface(state: LazyListState, overlap: Dp, grouped: Boolean): Modifier {
    val paper = collectionPaper()
    val card = MaterialTheme.colorScheme.surface
    val bar = LocalLibraryOverlap.current
    val inset = with(LocalDensity.current) { overlap.roundToPx() }
    val header = with(LocalDensity.current) { bar.roundToPx() }
    val ramp = with(LocalDensity.current) { 16.dp.roundToPx() }
    val distance by remember(state, inset, ramp) {
        derivedStateOf {
            val limit = maxOf(inset, ramp)
            if (state.firstVisibleItemIndex > 0) limit else state.firstVisibleItemScrollOffset.coerceAtMost(limit)
        }
    }
    return padding(top = 6.dp).layout { measurable, constraints ->
        val list = measurable.measure(constraints.offset(vertical = inset))
        layout(list.width, list.height - inset) { list.place(0, -inset) }
    }.clip(listShape).drawWithCache {
        val radius = CornerRadius(listRadius.toPx())
        val height = (inset + ramp).toFloat().coerceAtMost(size.height)
        val fade = Brush.verticalGradient(
            0f to paper, .45f to paper.copy(alpha = .94f), .74f to paper.copy(alpha = .65f),
            1f to paper.copy(alpha = 0f), startY = header.toFloat(), endY = maxOf(header + 1f, height),
        )
        // Only the first few pixels of scroll change the drawing. No per-row
        // masking, offscreen blending or backdrop capture is needed.
        onDrawWithContent {
            val travel = distance
            val top = (inset - travel).coerceAtLeast(0).toFloat()
            if (!grouped) drawRoundRect(card, Offset(0f, top), Size(size.width, size.height - top), radius)
            drawContent()
            if (travel > 0 && (header == 0 || inset > header)) drawRect(fade,
                topLeft = Offset(0f, header.toFloat()), size = Size(size.width, (height - header).coerceAtLeast(0f)),
                alpha = (travel.toFloat() / ramp).coerceAtMost(1f))
        }
    }
}

internal fun Modifier.libraryAction(checked: Boolean?, action: () -> Unit,
    select: (() -> Unit)? = null): Modifier = when {
    checked != null -> toggleable(checked, role = Role.Checkbox) { action() }
    select != null -> combinedClickable(onClick = action, onLongClickLabel = "多选", onLongClick = select)
    else -> clickable(onClick = action)
}

@Composable
private fun LibraryDestinations(history: Boolean, onSwitch: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    val position by androidx.compose.animation.core.animateFloatAsState(
        if (history) 1f else 0f, BrowserMotion.step(), label = "library selection")
    FloatingSurface(Modifier.fillMaxWidth().height(LibraryBarHeight), colors.surface) {
        Box(Modifier.fillMaxSize().padding(3.dp)) {
            Spacer(Modifier.fillMaxWidth(.5f).fillMaxHeight().graphicsLayer {
                translationX = size.width * position.coerceIn(0f, 1f) * direction
            }
                .background(colors.onSurface.copy(alpha = .085f), CircleShape))
            Row(Modifier.fillMaxSize().selectableGroup()) {
                repeat(2) { index ->
                    val past = index == 1
                    val label = if (past) "历史记录" else "书签"
                    Column(Modifier.weight(1f).fillMaxHeight().clip(CircleShape)
                        .selectable(history == past, role = Role.Tab) { if (history != past) onSwitch(past) }
                        .semantics { contentDescription = label },
                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(if (past) Icons.Filled.WatchLater else Icons.Filled.Bookmarks, null,
                            Modifier.size(24.dp), tint = colors.onSurface)
                        Text(if (past) "历史" else "书签", color = colors.onSurface, fontSize = 11.sp,
                            lineHeight = 15.sp, maxLines = 1, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
internal fun LibraryIssue(count: Int, entries: String) {
    Text("${count} 条${entries}无法读取，原记录已保留", Modifier.fillMaxWidth().padding(12.dp),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Most reads finish on the next frame. Avoid flashing a progress bar for them. */
@Composable
internal fun LibraryLoading() {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(240); visible = true }
    if (visible) BrowserProgress(Modifier.fillMaxWidth())
}
