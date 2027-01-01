package silverpoetry.rainium.window

import silverpoetry.rainium.design.R as Glyphs
import silverpoetry.rainium.design.NamedIconButton
import silverpoetry.rainium.design.scrollSemantics
import silverpoetry.rainium.design.BrowserCheckbox
import silverpoetry.rainium.platform.BrowserViewport
import silverpoetry.rainium.design.LocalGlassSource
import silverpoetry.rainium.design.LocalMiuix
import silverpoetry.rainium.design.glassSource
import silverpoetry.rainium.design.rememberGlassSource
import silverpoetry.rainium.design.supportsGlass
import android.view.Window
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import silverpoetry.rainium.browser.*
import kotlin.math.abs
import kotlin.math.roundToInt

private data class TabCardBounds(val card: Rect, val preview: Rect)

/** Retained only by a mounted grid cell. Read window positions on open/close,
 * not twice for every visible card on every scroll frame. */
private class TabCardGeometry {
    var card: LayoutCoordinates? = null
    var preview: LayoutCoordinates? = null

    fun bounds(): TabCardBounds? {
        val outer = card?.takeIf { it.isAttached } ?: return null
        val inner = preview?.takeIf { it.isAttached } ?: return null
        return TabCardBounds(Rect(outer.positionInRoot(), outer.size.toSize()),
            Rect(inner.positionInRoot(), inner.size.toSize()))
    }
}

internal class OverviewMotion {
    private val position = Animatable(0f)
    private var following by mutableStateOf<OverviewPull?>(null)
    val progress = derivedStateOf { following?.fraction ?: position.value }

    suspend fun follow(pull: OverviewPull): Boolean {
        // If the finger has left during first layout or capture, there was
        // no displayed drag to inherit. Start from the actual displayed frame.
        if (pull.release.isCompleted) return pull.release.await()
        following = pull
        val open = pull.release.await()
        position.snapTo(pull.fraction)
        following = null
        return open
    }

    suspend fun settle(open: Boolean, velocity: Float? = null) {
        position.stop()
        val target = if (open) 1f else 0f
        val distance = abs(position.value - target)
        if (distance == 0f) return
        if (velocity != null) {
            position.animateTo(target, spring(dampingRatio = .93f, stiffness = 510f, visibilityThreshold = .001f),
                initialVelocity = velocity)
            return
        }
        val spec = BrowserMotion.overview(open)
        val duration = (spec.durationMillis * distance).roundToInt().coerceAtLeast(1)
        position.animateTo(target, tween(duration, easing = spec.easing))
    }
}

/** A selected tab can precede its decoded wallpaper. Only the exact live home
 * may release the grid, including when returning from another privacy mode. */
internal class OverviewPresentation(val pull: OverviewPull? = null) {
    val motion = OverviewMotion()
    val busy = mutableStateOf(true)
    val returningState = mutableStateOf(false)
    var liveCard by mutableStateOf<HomeCard?>(null)
    val homeBars by derivedStateOf { motion.progress.value < .45f }
    var presentedHome by mutableStateOf<TabInfo?>(null)

    suspend fun awaitHome(target: TabInfo, current: () -> WindowState): Boolean = withTimeoutOrNull(1_500) {
        snapshotFlow {
            val state = current()
            when {
                state.selected != target -> false
                !state.home || presentedHome == target -> true
                else -> null
            }
        }.filterNotNull().first()
    } == true
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TabOverview(browser: BrowserViewport, state: WindowState, actions: BrowserActions,
    previews: TabPreviews, window: Window?, tablet: Boolean, presentation: OverviewPresentation) {
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val root = LocalView.current
    val latest by rememberUpdatedState(state)
    val motion = presentation.motion
    val progress = motion.progress
    val mode = actions.overviewMode ?: state.selected?.mode ?: BrowsingMode.REGULAR
    var recent by remember { mutableStateOf(false) }
    var query by remember(mode) { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var busy by presentation.busy
    var returning by presentation.returningState
    var anchor by remember { mutableStateOf<TabCardBounds?>(null) }
    var movingTitle by remember { mutableStateOf("") }
    var zoom by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf<TabId?>(null) }
    val viewport = remember { previews.viewport }
    var ready by remember { mutableStateOf(false) }
    var gridBounds by remember { mutableStateOf(Rect.Zero) }
    val list = actions.options[Option.TAB_LIST]
    val fromBottom = actions.options[Option.TABS_FROM_BOTTOM]
    val targets = remember { mutableMapOf<TabId, TabCardGeometry>() }
    val closed = remember(browser, mode, state.tabs, recent, actions.pendingUndo) {
        if (mode == BrowsingMode.REGULAR) browser.recentlyClosed() else emptyList()
    }
    var selection by remember(mode) { mutableStateOf<Set<TabId>?>(null) }
    var closing by remember(mode) { mutableStateOf<Set<TabId>?>(null) }
    val selecting = selection != null
    fun confirmClose(ids: Set<TabId>) {
        closing = null
        selection = null
        actions.closeTabs(ids)
    }
    fun askClose(ids: Set<TabId>) {
        if (ids.size > 1 || mode == BrowsingMode.PRIVATE && selecting) closing = ids
        else confirmClose(ids)
    }
    fun toggle(id: TabId) {
        val old = selection.orEmpty()
        selection = if (id in old) old - id else old + id
    }
    fun start(tab: TabInfo?) {
        val bounds = tab?.id?.let(targets::get)?.bounds()?.takeIf {
            it.card.top >= gridBounds.top - 1 && it.card.bottom <= gridBounds.bottom + 1 &&
                it.card.width > 0 && it.preview.width > 0 && it.preview.height > 0
        }
        anchor = bounds
        movingTitle = tab?.id?.let { latest.titles[it] }.orEmpty().ifBlank { "新标签页" }
        active = tab?.id
        zoom = !list && tab != null && tab.mode == mode &&
            bounds != null && viewport.width > 0 && viewport.height > 0
        presentation.liveCard = if (zoom && tab != null && bounds != null &&
            tab.mode == BrowsingMode.REGULAR && latest.home && latest.selected == tab && previews[tab.id] != null
        ) HomeCard(tab, bounds.preview) else null
    }
    suspend fun settle(open: Boolean, velocity: Float? = null) {
        motion.settle(open, velocity)
        if (open) {
            zoom = false
            presentation.liveCard = null
            returning = false
            busy = false
        } else {
            withFrameNanos { }
            actions.dismissOverview()
        }
    }
    LaunchedEffect(state.selected, state.tabs, state.titles, state.origins, list) {
        if (!list) previews.checkBackground(latest, browser)
    }
    LaunchedEffect(Unit) {
        val pull = presentation.pull
        if (pull != null && pull.tab != latest.selected) {
            actions.dismissOverview()
            return@LaunchedEffect
        }
        // The live home can follow immediately when its resting image still
        // matches this layout, viewport and clock minute.
        if (!list) previews.capture(latest, browser, window, root,
            warm = pull != null && latest.home && previews[pull.tab.id] != null)
        ready = true
        repeat(3) {
            if (!list && latest.selected?.id?.let(targets::get)?.preview?.isAttached != true) withFrameNanos { }
        }
        if (returning) return@LaunchedEffect
        if (pull != null && pull.tab != latest.selected) {
            actions.dismissOverview()
            return@LaunchedEffect
        }
        start(latest.selected)
        if (pull == null) settle(true) else {
            val open = motion.follow(pull) && pull.tab == latest.selected && !returning
            returning = !open
            settle(open, pull.velocity)
        }
    }
    fun leave(target: TabInfo?, create: Boolean = false) {
        if (busy) return
        busy = true
        returning = true
        scope.launch {
            // Keep the grid opaque until the new selection is published. A deleted or
            // rejected target leaves the overview usable and never reveals the old page.
            val published = when {
                create -> actions.createTab(mode)?.awaitDestination(snapshotFlow { latest }) == true
                target != null && target != latest.selected -> {
                    browser.select(target.id)
                    awaitSelection(target, snapshotFlow { latest })
                }
                else -> true
            }
            val home = latest.selected?.takeIf { latest.home }
            if (!published || home != null && !presentation.awaitHome(home) { latest }) {
                returning = false
                busy = false
                return@launch
            }
            start(target)
            settle(false)
        }
    }
    fun back() {
        when {
            returning -> return
            !ready -> actions.dismiss()
            busy && presentation.pull?.release?.isCompleted == false -> presentation.pull.finish(false)
            busy -> {
                returning = true
                scope.launch { settle(false) }
            }
            selecting -> selection = null
            searching -> { searching = false; query = "" }
            recent -> recent = false
            else -> leave(latest.selected)
        }
    }
    BackHandler { back() }
    // Measure the still-invisible grid while PixelCopy is in flight. Its first
    // placement and the capture must both finish before the shared transition.
    val term = query.trim()
    val entries = remember(state.tabs, mode, term, state.titles, state.origins) {
        state.tabs.filter { tab -> tab.mode == mode && (term.isEmpty() ||
            state.titles[tab.id].orEmpty().ifBlank { "新标签页" }.contains(term, true) ||
            mode == BrowsingMode.REGULAR && state.origins[tab.id]?.label?.contains(term, true) == true) }
    }
    val floating = LocalMiuix.current
    val paper = overviewPaper()
    // A group never receives the previous group's backdrop, even during dismissal.
    val source = key(mode) {
        if (floating && actions.options[Option.DOCK_BLUR] && supportsGlass()) rememberGlassSource() else null
    }
    val removable = remember(entries, state.pinned) {
        entries.mapNotNullTo(linkedSetOf()) { it.id.takeUnless(state.pinned::contains) }
    }
    val chosen = remember(entries, selection) {
        val picked = selection.orEmpty()
        if (picked.isEmpty()) emptySet() else entries.mapNotNullTo(linkedSetOf()) { it.id.takeIf(picked::contains) }
    }
    closing?.let { ids ->
        TabBatchConfirmation(ids.size, mode == BrowsingMode.PRIVATE, cancel = { closing = null }) {
            confirmClose(ids)
        }
    }
    Box(Modifier.fillMaxSize().then(if (ready) Modifier else Modifier.clearAndSetSemantics {})) {
        val bitmap = if (zoom && mode == BrowsingMode.REGULAR) active?.let { previews[it] } else null
        // A web surface needs a mask during the handoff. The local home already
        // fills the window. A second paper layer would flash through its fading card.
        val home = state.home && state.selected?.id == active
        val liveHome = presentation.liveCard?.matches(state) == true
        if (zoom && !home) Canvas(Modifier.matchParentSize()) {
            val live = if (returning) previews.viewport else viewport
            drawRect(paper, live.topLeft, live.size, alpha = cardOpacity(progress.value, bitmap != null, home = false))
        }
        val safe = WindowInsets.safeDrawing
        val bottomInset = safe.asPaddingValues().calculateBottomPadding()
        val contentInsets = if (floating) safe.only(WindowInsetsSides.Horizontal)
            else safe.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
        val topInset = if (floating) safe.asPaddingValues().calculateTopPadding() else 0.dp
        Box(Modifier.fillMaxSize().graphicsLayer {
            alpha = when {
                liveHome -> 1f
                zoom -> (progress.value * 1.35f).coerceAtMost(1f)
                else -> progress.value
            }
        }.background(paper).windowInsetsPadding(contentInsets), contentAlignment = Alignment.TopCenter) {
            val addLabel = if (mode == BrowsingMode.PRIVATE) "新建无痕标签" else "新建标签"
            val openRecent: () -> Unit = { recent = true; searching = false; query = "" }
            val title = when {
                recent -> "最近关闭"
                selecting -> "已选 " + chosen.size
                else -> "标签页"
            }
            val tools: @Composable () -> Unit = {
                    when {
                        recent -> TextButton({
                            browser.forgetClosed()
                            actions.pendingUndo?.let { actions.clearUndo(it.key) }
                            recent = false
                        }) { Text("清除") }
                        selecting -> {
                            val all = chosen.size == entries.size
                            TextButton({ selection = if (all) emptySet() else entries.mapTo(linkedSetOf()) { it.id } }) {
                                Text(if (all) "全不选" else "全选")
                            }
                            val one = chosen.singleOrNull()
                            if (one != null && mode == BrowsingMode.REGULAR) {
                                val pinned = one in state.pinned
                                IconButton({ if (browser.pin(one, !pinned)) selection = null }) {
                                    Icon(if (pinned) androidx.compose.material.icons.Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                        if (pinned) "取消固定" else "固定标签页")
                                }
                            }
                            IconButton({ askClose(chosen) }, enabled = chosen.isNotEmpty()) {
                                Icon(Icons.Outlined.DeleteOutline, "关闭所选标签")
                            }
                        }
                        else -> TabCommands(list, closed.isNotEmpty(), entries.isNotEmpty(), removable.isNotEmpty() && !searching,
                            search = if (floating) null else { { searching = !searching; query = "" } },
                            switch = { actions.options.set(Option.TAB_LIST, !list) },
                            select = { selection = emptySet() },
                            recent = openRecent,
                            close = { askClose(removable) })
                    }
            }
            BoxWithConstraints(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
                val upper = tablet && maxWidth >= 542.dp
                val countRoom = if (upper) maxWidth - 344.dp else maxWidth - 136.dp
                val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
                val groups = remember(state.tabs, floating, countRoom, scale) {
                    BrowsingMode.entries.map { group ->
                        val label = if (group == BrowsingMode.PRIVATE) "无痕" else "普通"
                        val count = state.tabs.count { it.mode == group }.toString()
                        val needs = 72.dp + (96 + count.length * 22).dp * scale
                        if (floating && countRoom < needs) label else label + "  " + count
                    }
                }
                val topSpace = topInset + when {
                    !floating -> TabGridSize.edge.dp
                    searching -> 82.dp
                    else -> 72.dp
                }
                val bottomSpace = bottomInset + when {
                    !floating -> 110.dp
                    upper || searching || selecting -> 24.dp
                    else -> 82.dp
                }
                Column(Modifier.widthIn(max = if (list) 760.dp else 1320.dp).fillMaxSize()
                    .glassSource(source).background(paper)) {
                    if (!floating) TopAppBar(
                        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        navigationIcon = { IconButton(::back) {
                            if (selecting) Icon(painterResource(R.drawable.ic_close), "退出选择")
                            else Icon(painterResource(Glyphs.drawable.ic_back), "返回")
                        } },
                        windowInsets = WindowInsets(0), colors = TopAppBarDefaults.topAppBarColors(containerColor = paper),
                        actions = { tools() }
                    )
                    if (recent) {
                        RecentTabRows(closed, actions::restoreClosed, if (floating) PaddingValues(top = topSpace) else PaddingValues())
                    } else {
                        if (!floating) {
                            PrimaryTabRow(mode.ordinal, containerColor = paper) {
                                for (group in BrowsingMode.entries) Tab(group == mode, { actions.showTabGroup(group) },
                                    enabled = !selecting, text = { Text(groups[group.ordinal]) })
                            }
                            if (searching && !selecting) LibrarySearch(query, "搜索标签页", Modifier.padding(14.dp)) { query = it }
                        }
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            val sizing = TabGridSize.fit(maxWidth.value, (maxHeight - topInset).value.coerceAtLeast(1f),
                                viewport.width / viewport.height.coerceAtLeast(1f))
                            val cols = if (list) 1 else sizing.columns
                            if (entries.isEmpty()) Text(if (query.isBlank()) "暂无标签页" else "没有匹配的标签页",
                                Modifier.align(Alignment.Center), color = colors.onSurfaceVariant)
                            key(mode, list, cols, query, fromBottom) {
                                val cell: @Composable (TabInfo, Modifier) -> Unit = { tab, item ->
                                    val name = state.titles[tab.id].orEmpty().ifBlank { "新标签页" }
                                    val current = if (selecting) tab.id in chosen else tab == state.selected || tab.id in state.highlighted
                                    val frame = previews[tab.id].takeIf { mode == BrowsingMode.REGULAR }
                                    val geometry = remember(tab.id, list) { TabCardGeometry() }
                                    DisposableEffect(tab.id, geometry) {
                                        targets[tab.id] = geometry
                                        onDispose { targets.remove(tab.id, geometry) }
                                    }
                                    val covered = zoom && tab.id == active
                                    SwipeTab(
                                        modifier = item
                                            .graphicsLayer { alpha = if (covered) 0f else 1f },
                                        enabled = !busy && !selecting && closing == null && tab.id !in state.pinned,
                                        close = { actions.dismissBySwipe(tab) }
                                    ) {
                                        OverviewCard(state, tab, name, current, mode, list, busy, frame, sizing.previewRatio,
                                            selecting = selecting, toggle = { toggle(tab.id) },
                                            close = { actions.closeTabs(setOf(tab.id)) }, moving = covered,
                                            geometry = geometry,
                                            leave = { if (selecting) toggle(tab.id) else leave(tab) })
                                    }
                                }
                                val field = Modifier.fillMaxSize().onGloballyPositioned { gridBounds = it.boundsInRoot() }
                                val padding = PaddingValues(start = TabGridSize.edge.dp, end = TabGridSize.edge.dp,
                                    top = topSpace, bottom = bottomSpace)
                                // Anchor rows, never reorder the model. The single-card shortcut must
                                // use the same edge as the grid for the shared preview transition.
                                val edge = if (fromBottom) Alignment.Bottom else Alignment.Top
                                // The first window normally has just one card. Avoid bootstrapping
                                // lazy layout and its prefetch/scroll machinery for a single fixed row.
                                // Keep the full grid when a gesture removes a card from a larger group.
                                val singleCard = remember { entries.size == 1 }
                                if (singleCard && !list && entries.size == 1 &&
                                    maxHeight >= topSpace + bottomSpace + 308.dp && scale <= 1.25f) {
                                    Row(field.padding(padding), verticalAlignment = edge,
                                        horizontalArrangement = Arrangement.spacedBy(TabGridSize.spacing.dp)) {
                                        repeat(cols) { i ->
                                            val tab = entries.getOrNull(i)
                                            if (tab == null) Spacer(Modifier.weight(1f))
                                            else key(tab.id) { cell(tab, Modifier.weight(1f)) }
                                        }
                                    }
                                } else {
                                    val index = entries.indexOf(state.selected).coerceAtLeast(0)
                                    val grid = rememberLazyGridState(index / cols * cols)
                                    LazyVerticalGrid(GridCells.Fixed(cols), state = grid, reverseLayout = fromBottom,
                                        modifier = field.scrollSemantics(grid), contentPadding = padding,
                                        horizontalArrangement = Arrangement.spacedBy(TabGridSize.spacing.dp),
                                        verticalArrangement = Arrangement.spacedBy(if (list) 4.dp else TabGridSize.edge.dp, edge)) {
                                        items(entries, key = { it.id.value }, contentType = { list }) { tab ->
                                            cell(tab, Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null))
                                        }
                                    }
                                }
                            }
                            if (!selecting && !floating) ExtendedFloatingActionButton(
                                text = { Text(addLabel, Modifier.clearAndSetSemantics {}) },
                                icon = { Icon(painterResource(Glyphs.drawable.ic_add), null) },
                                onClick = { leave(null, create = true) },
                                modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = bottomInset).padding(20.dp)
                                    .semantics { contentDescription = addLabel })
                        }
                    }
                }
                CompositionLocalProvider(LocalGlassSource provides source) {
                    if (!recent && !selecting && mode == BrowsingMode.REGULAR) {
                        TabUndo(actions, Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp)
                            .padding(bottom = if (floating) bottomSpace else bottomInset + 94.dp).widthIn(max = 480.dp))
                    }
                    if (floating) {
                        // Only the controls are inset. Let scrolling cards and shadows
                        // travel through the same full-height transition as the page.
                        StatusLegibility(topInset, paper)
                        val entering = if (liveHome) Modifier.graphicsLayer {
                            alpha = ((progress.value - .14f) / .32f).coerceIn(0f, 1f)
                        } else Modifier
                        Box(Modifier.matchParentSize().then(entering).windowInsetsPadding(safe.only(WindowInsetsSides.Vertical))) {
                            OverviewChrome(upper, groups, mode.ordinal, { actions.showTabGroup(BrowsingMode.entries[it]) },
                                addLabel, { leave(null, create = true) }, openRecent.takeIf { closed.isNotEmpty() },
                                done = {
                                    val target = entries.firstOrNull { it == state.selected }
                                        ?: entries.firstOrNull { it.id in state.highlighted } ?: entries.lastOrNull()
                                    leave(target ?: state.selected)
                                },
                                selecting, recent, title, tools, searching, { searching = true }, query, { query = it }, ::back)
                        }
                    }
                }
            }
        }
        val bounds = anchor
        if (zoom && bounds != null) {
            MovingTabCard(bitmap, mode == BrowsingMode.PRIVATE, home, liveHome, bounds, movingTitle,
                if (mode == BrowsingMode.REGULAR) active?.let { state.origins[it] } else null, progress) {
                if (returning) previews.viewport else viewport
            }
        }
        if (busy) Box(Modifier.matchParentSize().blockMovingTouches(true))
    }
}

@Composable
private fun OverviewCard(
    state: WindowState, tab: TabInfo, name: String, current: Boolean,
    mode: BrowsingMode, list: Boolean, busy: Boolean, frame: ImageBitmap?, ratio: Float,
    selecting: Boolean, toggle: () -> Unit, close: () -> Unit, moving: Boolean, geometry: TabCardGeometry, leave: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val floating = LocalMiuix.current
    val shape = RoundedCornerShape(20.dp)
    Surface(modifier = Modifier.fillMaxWidth().clip(shape).semantics { selected = current }
        .combinedClickable(enabled = !busy, onClick = leave, onLongClickLabel = "选择标签页", onLongClick = toggle),
        color = if (current && !floating) colors.secondaryContainer else colors.surfaceContainerLowest,
        shape = shape,
        border = if (current) BorderStroke(if (floating) 1.5.dp else 2.dp, colors.primary) else null) {
        Column(if (list) Modifier else Modifier.onPlaced { geometry.card = it }) {
            Row(Modifier.padding(start = 12.dp).heightIn(min = if (list) 66.dp else TabGridSize.heading.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (tab.id in state.pinned) Icon(Icons.Outlined.PushPin, "已固定",
                    Modifier.padding(end = 4.dp).size(18.dp), tint = colors.primary)
                else if (list && mode == BrowsingMode.REGULAR) OriginIcon(state.origins[tab.id],
                    Modifier.padding(end = 8.dp).size(18.dp)) {}
                Text(name, Modifier.weight(1f), style = if (list) MaterialTheme.typography.titleMedium
                    else MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (selecting) BrowserCheckbox(current, null, modifier = Modifier.size(48.dp))
                else NamedIconButton("关闭 $name", close, enabled = !busy) {
                    Icon(painterResource(R.drawable.ic_close), null,
                        if (floating) Modifier.size(18.dp) else Modifier,
                        tint = if (floating) colors.onSurfaceVariant else LocalContentColor.current)
                }
            }
            if (!list) {
                Box(Modifier.padding(start = TabGridSize.inset.dp, end = TabGridSize.inset.dp, bottom = TabGridSize.inset.dp)
                    .fillMaxWidth().aspectRatio(ratio).clip(RoundedCornerShape(14.dp))
                    .background(colors.surface).onPlaced { geometry.preview = it }, contentAlignment = Alignment.Center) {
                    if (!moving && frame == null) {
                        TabPlaceholder(mode == BrowsingMode.PRIVATE,
                            if (mode == BrowsingMode.REGULAR) state.origins[tab.id] else null)
                    } else if (!moving && frame != null) {
                        Image(frame, null, Modifier.fillMaxSize(), alignment = Alignment.TopCenter,
                            contentScale = ContentScale.Crop)
                    }
                }
            }
        }
    }
}

// Without a capture (private tab or eviction), animate the existing card shell
// and icon over the live home. Never expand a solid placeholder into the page.
internal fun cardOpacity(progress: Float, captured: Boolean, home: Boolean): Float = when {
    home && !captured -> 0f
    captured && !home -> progress * 8f
    else -> progress * 3f
}.coerceIn(0f, 1f)

/** The grid card and the live page are two endpoints of this single moving card. */
@Composable
private fun TabPlaceholder(privateMode: Boolean, origin: IconOrigin?, modifier: Modifier = Modifier) {
    Box(modifier.size(26.dp), contentAlignment = Alignment.Center) {
        if (privateMode) {
            Icon(painterResource(R.drawable.ic_private_view), "无痕标签", Modifier.size(22.dp))
        } else OriginIcon(origin, Modifier.fillMaxSize()) {
            Icon(painterResource(R.drawable.ic_globe), null, Modifier.size(24.dp))
        }
    }
}

@Composable
private fun MovingTabCard(bitmap: ImageBitmap?, privateMode: Boolean, home: Boolean, liveHome: Boolean,
    bounds: TabCardBounds, title: String, iconOrigin: IconOrigin?, progress: State<Float>, live: () -> Rect) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val width = with(density) { bounds.card.width.toDp() }
    val miuix = LocalMiuix.current
    val header = with(density) { (bounds.preview.top - bounds.card.top).coerceAtLeast(0f).toDp() }
    fun chromeAlpha(p: Float) = ((p - .36f) / .54f).coerceIn(0f, 1f)
    Box(Modifier.fillMaxSize().clearAndSetSemantics {}.drawWithCache {
        val pixels = if (liveHome) null else bitmap?.asAndroidBitmap()
        val imagePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or
            android.graphics.Paint.FILTER_BITMAP_FLAG)
        val shader = pixels?.let { android.graphics.BitmapShader(it, android.graphics.Shader.TileMode.CLAMP,
            android.graphics.Shader.TileMode.CLAMP) }
        imagePaint.color = colors.surface.toArgb()
        imagePaint.shader = shader
        val shellPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        val borderPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
        }
        val transform = android.graphics.Matrix()
        val source = android.graphics.RectF(0f, 0f, (pixels?.width ?: 1).toFloat(), (pixels?.height ?: 1).toFloat())
        val destination = android.graphics.RectF()
        val round = 20.dp.toPx()
        val imageRound = 14.dp.toPx()
        val stroke = (if (miuix) 1.5.dp else 2.dp).toPx()
        onDrawBehind {
            val p = progress.value.coerceIn(0f, 1f)
            val origin = live()
            if (origin.width <= 0f || origin.height <= 0f) return@onDrawBehind
            val card = interpolateBounds(origin, bounds.card, p)
            val preview = interpolateBounds(origin, bounds.preview, p)
            val alpha = chromeAlpha(p)
            val opacity = if (liveHome) 0 else (255 * cardOpacity(p, bitmap != null, home)).roundToInt()
            imagePaint.alpha = opacity
            destination.set(preview.left, preview.top, preview.right, preview.bottom)
            // Match the resting card's TopCenter + Crop at every frame. Scaling
            // X and Y independently distorts text, then jumps on the final frame.
            val scale = maxOf(preview.width / source.width(), preview.height / source.height())
            transform.setScale(scale, scale)
            transform.postTranslate(preview.left + (preview.width - scale * source.width()) * .5f, preview.top)
            shader?.setLocalMatrix(transform)
            drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas
                val radius = round * cornerProgress(p)
                shellPaint.color = (if (miuix) colors.surfaceContainerLowest else colors.secondaryContainer).copy(alpha = alpha).toArgb()
                native.drawRoundRect(card.left, card.top, card.right, card.bottom, radius, radius, shellPaint)
                if (opacity > 0) native.drawRoundRect(destination, imageRound * cornerProgress(p), imageRound * cornerProgress(p), imagePaint)
                borderPaint.color = colors.primary.copy(alpha = alpha).toArgb()
                borderPaint.strokeWidth = stroke * p
                val inset = borderPaint.strokeWidth / 2f
                native.drawRoundRect(card.left + inset, card.top + inset, card.right - inset, card.bottom - inset,
                    radius, radius, borderPaint)
            }
        }
    }) {
        // Private tabs animate the same bounds without ever capturing page pixels.
        if (!liveHome && bitmap == null) TabPlaceholder(privateMode, iconOrigin, Modifier.graphicsLayer {
            val preview = interpolateBounds(live(), bounds.preview, progress.value)
            translationX = preview.center.x - size.width / 2f
            translationY = preview.center.y - size.height / 2f
            alpha = chromeAlpha(progress.value)
        })
        Row(Modifier.width(width).height(header).graphicsLayer {
            val p = progress.value.coerceIn(0f, 1f)
            val origin = live()
            val card = interpolateBounds(origin, bounds.card, p)
            val preview = interpolateBounds(origin, bounds.preview, p)
            transformOrigin = TransformOrigin(0f, 0f)
            // The label only appears once the header has room. Keep the
            // glyphs and close icon at the same aspect ratio at every scale.
            val space = (preview.top - card.top).coerceAtLeast(0f)
            val scale = (space / size.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
            translationX = card.center.x - size.width * scale / 2f
            translationY = card.top + (space - size.height * scale) / 2f
            scaleX = scale
            scaleY = scale
            alpha = ((scale - .52f) / .42f).coerceIn(0f, 1f)
        }.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                color = if (miuix) colors.onSurface else colors.onSecondaryContainer,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_close), null, if (miuix) Modifier.size(18.dp) else Modifier,
                    tint = if (miuix) colors.onSurfaceVariant else colors.onSecondaryContainer)
            }
        }
    }
}
