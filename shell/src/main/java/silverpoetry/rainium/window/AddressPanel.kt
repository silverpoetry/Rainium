package silverpoetry.rainium.window

import silverpoetry.rainium.design.browserHorizontalScroll
import silverpoetry.rainium.design.readOnlyLabel
import silverpoetry.rainium.design.scrollSemantics
import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import silverpoetry.rainium.design.GlassSource
import silverpoetry.rainium.design.LocalGlassSource
import silverpoetry.rainium.design.browserGlass
import silverpoetry.rainium.design.FloatingIcon
import silverpoetry.rainium.design.ClearFieldButton
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.foundation.background
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.error as describeError
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalView
import kotlin.math.roundToInt
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.input.key.*
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.design.R as Icons
import silverpoetry.rainium.feature.search.EngineBadge
import silverpoetry.rainium.search.*

internal const val TabletInputMinDp = 292

/** Only the live IME edge can move the input. During a reversal the results
 * may temporarily be taller than the free space. Clip them above the field. */
internal fun addressPanelY(top: Int?, above: Boolean, fieldHeight: Int, panelHeight: Int, edge: Int): Int =
    when {
        top == null -> edge - panelHeight
        above -> minOf(top + fieldHeight, edge) - panelHeight
        else -> minOf(top, edge - fieldHeight).coerceAtLeast(0)
    }

@Composable
internal fun AddressPanel(state: WindowState, catalog: SearchCatalog?, browser: BrowserWindow,
    source: InputSource, bookmarks: Bookmarks?, options: BrowserPreferences, anchorY: Float?, sharedText: String?,
    wide: Boolean, addressSlot: androidx.compose.ui.geometry.Rect?,
    navigate: (String) -> Boolean, close: () -> Unit, floating: Boolean, focusWidthDp: Int?,
    toolbarGlass: GlassSource?, fieldInk: Color?, settingsOpen: Boolean, openSettings: (() -> Unit)?, paneOriginX: Float) {
    val keyboard = LocalSoftwareKeyboardController.current
    val manager = LocalFocusManager.current
    val address = remember { sharedText ?: state.failedInitialAddress ?: if (state.home) "" else state.address }
    val terms = remember {
        if (sharedText == null && state.failure == null && source == InputSource.ADDRESS_BAR)
            catalog?.termsFor(address) else null
    }
    val initial = terms?.query ?: address
    var showUrl by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf(initial) }
    var draftSelection by remember { mutableStateOf(TextRange(0, initial.length)) }
    // Keep unsent queries in this editor only, including private tabs.
    val text = remember {
        TextFieldState(initial, if (sharedText == null) TextRange(0, initial.length) else TextRange(initial.length))
    }
    val dismiss: () -> Unit = {
        // Release selection popups before disposing the editor and its owner.
        if (!text.selection.collapsed) text.edit { selection = TextRange(selection.end) }
        keyboard?.hide()
        manager.clearFocus(force = true)
        close()
    }
    val imeVisible = WindowInsets.isImeVisible
    // The platform usually consumes Back before Compose while the IME is up.
    // If Back reaches us, follow the same two-step contract.
    var chooseEngine by remember(floating) { mutableStateOf(false) }
    BackHandler(enabled = !settingsOpen) {
        when {
            chooseEngine -> chooseEngine = false
            imeVisible -> keyboard?.hide()
            else -> dismiss()
        }
    }
    val value = text.text.toString()
    var overrideEngine by remember { mutableStateOf(terms?.engine?.id) }
    var restoreSelection by remember { mutableStateOf<TextRange?>(null) }
    val temporary = overrideEngine?.takeIf { id -> catalog?.engines?.any { it.id == id } == true }
    var error by remember(value) { mutableStateOf("") }
    val privateMode = state.selected?.mode == BrowsingMode.PRIVATE
    val current = temporary ?: catalog?.selected(source.scope)?.id
    val currentEngine = catalog?.engines?.firstOrNull { it.id == current }
    // Opening the original URL is a deliberate action in this menu.
    // Keep its Copy/Query controls visible until the user actually edits it.
    LaunchedEffect(value) {
        if (value != if (showUrl) address else draft) chooseEngine = false
    }
    val focus = remember { FocusRequester() }
    val query = if (settingsOpen || value == initial || value == address || text.composition != null) "" else value
    val tabsEnabled = options[Option.SUGGEST_TABS]
    val matches = remember(query, tabsEnabled, state.tabs, state.selected, state.home, state.titles, state.origins) {
        if (!tabsEnabled || query.isBlank()) emptyList() else state.matchingTabs(query)
    }
    val books = bookmarkMatches(if (state.selected?.mode == BrowsingMode.REGULAR && options[Option.SUGGEST_BOOKMARKS]) bookmarks else null, query)
    val history = historyMatches(if (privateMode || !options[Option.SUGGEST_HISTORY]) null else browser.historyStore, query)
    val saved = if (matches.isEmpty()) books else books.filterNot {
        state.matchesOpenPage(matches, it.value.url, browser::matchesDocument)
    }
    val visits = if (matches.isEmpty() && saved.isEmpty()) history else history.filterNot { visit ->
        saved.any { it.value.url == visit.url } ||
            state.matchesOpenPage(matches, visit.url, browser::matchesDocument)
    }

    val suggestions = rememberSuggestions(SuggestionProvider.forEngine(currentEngine),
        suggestionQuery(query, catalog?.onlineSuggestions == true && !chooseEngine,
            state.selected?.mode == BrowsingMode.REGULAR, sharedText != null || showUrl,
            text.composition != null, !text.selection.collapsed))
    val suggestionLabel = "${currentEngine?.name.orEmpty()}建议"

    fun submit() {
        val target = catalog?.let { engines ->
            val input = text.text.toString()
            if (!showUrl && terms != null && input == terms.query) {
                val engine = engines.engines.firstOrNull { it.id == current } ?: engines.selected(source.scope)
                Destination.Query(engine.search(input), engine)
            } else SearchResolver.resolve(input, source, engines, temporary)
        }
        val url = when (target) {
            is Destination.Web -> target.url
            is Destination.Query -> target.url
            else -> {
                error = when (target) {
                    Destination.Error.TOO_LONG -> "输入内容过长"
                    Destination.Error.INVALID_ADDRESS -> "网址格式有误"
                    Destination.Error.EMPTY -> "请输入网址或关键词"
                    else -> "搜索引擎不可用"
                }
                return
            }
        }
        if (navigate(url)) dismiss() else error = "无法打开，请检查网址和端口"
    }

    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    var searchShown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { searchShown = true }
    val fromTop = anchorY != null
    // Keep the entire focused field on the original home capsule. The keyboard
    // can push a low widget up, but suggestions must not re-centre the input.
    val home = source == InputSource.HOME && floating && addressSlot != null
    val hasGlass = LocalGlassSource.current != null
    val capsule = (floating || wide) && hasGlass
    val inputInk = fieldInk?.takeIf { floating && toolbarGlass != null } ?: colors.onSurface
    val fieldFill = if (floating && wide) colors.tabletControl else colors.surface
    // IME insets are window-relative. A pane that ends above the keyboard
    // must not lose the height of a second, nonexistent keyboard.
    val root = LocalView.current.rootView
    var below by remember(root) { mutableIntStateOf(0) }
    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { bounds ->
        below = (root.height - bounds.positionInWindow().y.roundToInt() - bounds.size.height).coerceAtLeast(0)
    }.onPreviewKeyEvent {
        if (it.key != Key.Escape || it.type != KeyEventType.KeyDown) false
        else { dismiss(); true }
    }) {
        val shade = when {
            floating && toolbarGlass != null && silverpoetry.rainium.design.LocalLiquidGlass.current -> 0f
            wide && floating -> .045f
            hasGlass -> .16f
            wide -> .20f
            floating -> .26f
            else -> .36f
        }
        // A popup can receive its full-page backdrop after the first frame.
        // Changing the material must not restart the editor's appearance.
        val reveal by androidx.compose.animation.core.animateFloatAsState(
            targetValue = if (searchShown) 1f else 0f,
            animationSpec = androidx.compose.animation.core.tween(160, easing = BrowserMotion.easing),
            label = "Search background")
        Spacer(Modifier.matchParentSize().graphicsLayer { alpha = reveal * shade }
            .background(androidx.compose.ui.graphics.Color.Black)
            .clickable(interactionSource = null, indication = null, onClick = dismiss))
        val ime = WindowInsets.ime
        val target = WindowInsets.imeAnimationTarget
        val top = ((anchorY ?: 0f) - insets.getTop(density)).roundToInt().coerceAtLeast(0)
        // Home already supplies pane coordinates. The toolbar supplies a root
        // rect for the expansion clip. Freeze it while hidden controls relayout.
        val pinned = remember(wide, constraints.maxWidth, paneOriginX, source, addressSlot != null) {
            addressSlot?.takeIf { wide && source != InputSource.HOME && it.width > 0f }
        }
        // Keep the input fixed when suggestions alone would collide with the keyboard.
        val above = home && with(density) {
            val bottom = maxOf(insets.getBottom(this), target.getBottom(this) - below)
            top + addressSlot.height.roundToInt() + 80.dp.roundToPx() >
                constraints.maxHeight - bottom - insets.getTop(this)
        }
        // Own the editor until explicit dismissal, independently of keyboard visibility.
        var keyboardSeen by remember { mutableStateOf(false) }
        LaunchedEffect(imeVisible, settingsOpen) {
            if (settingsOpen) keyboardSeen = false
            else if (imeVisible) keyboardSeen = true
            else if (keyboardSeen) {
                if (!text.selection.collapsed) text.edit { selection = TextRange(selection.end) }
                manager.clearFocus(force = true)
            }
        }
        // An IME may be floating, on a different display, or intentionally hidden.
        // Visibility follows the search state. Insets only control its geometry.
        if (!fromTop && !floating) Spacer(Modifier.align(Alignment.BottomCenter)
            .fillMaxWidth().windowInsetsBottomHeight(insets).background(colors.surfaceContainerLow))
        // Clip the moving editor at the window, outside its interaction insets.
        Box(Modifier.fillMaxSize().clipToBounds().windowInsetsPadding(insets).layout { measurable, constraints ->
            val scale = this
            val bottom = insets.getBottom(scale)
            val limit = (constraints.maxHeight - 64.dp.roundToPx()).coerceAtLeast(0)
            val reserved = (target.getBottom(this) - below - bottom).coerceIn(0, limit)
            val available = constraints.maxHeight - reserved
            // Keep the editor at the tap location as asynchronous matches arrive.
            val minimum = when {
                home -> addressSlot.height.roundToInt()
                wide -> TabletNavigationHeight.roundToPx()
                else -> 64.dp.roundToPx()
            }
            val anchor = top.coerceAtMost((available - minimum).coerceAtLeast(0))
            val fieldBottom = (top + minimum).coerceAtMost(constraints.maxHeight)
            val width = when {
                home -> addressSlot.width.roundToInt().coerceIn(0, constraints.maxWidth)
                pinned == null -> constraints.maxWidth
                focusWidthDp != null -> {
                    // Grow within the free span. If there is no usable typing
                    // space left, cover the sides while editing in split view.
                    val targetWidth = maxOf(TabletInputMinDp.dp.roundToPx(), focusWidthDp.dp.roundToPx())
                    minOf(constraints.maxWidth - 16.dp.roundToPx(), targetWidth).coerceAtLeast(0)
                }
                else -> minOf(constraints.maxWidth - 24.dp.roundToPx(),
                    maxOf(pinned.width.toInt(), 392.dp.roundToPx())).coerceAtLeast(0)
            }
            val panel = measurable.measure(constraints.copy(minWidth = width, maxWidth = width,
                minHeight = 0, maxHeight = if (above) minOf(fieldBottom, available) else available - anchor))
            val center = if (home) addressSlot.left.roundToInt() - insets.getLeft(this, layoutDirection) + panel.width / 2
                else if (pinned == null) constraints.maxWidth / 2 else
                (pinned.center.x - paneOriginX).roundToInt() - insets.getLeft(this, layoutDirection)
            val x = (center - panel.width / 2).coerceIn(0, constraints.maxWidth - panel.width)
            layout(constraints.maxWidth, constraints.maxHeight) {
                // Only move the layer on animation frames. Measuring and composing the
                // chips and results list depends on the final keyboard size.
                panel.placeWithLayer(x, 0) {
                    val edge = constraints.maxHeight - (ime.getBottom(scale) - below - bottom).coerceIn(0, limit)
                    // The IME target changes immediately on both show and hide.
                    // Only the live edge may displace the field, never results.
                    translationY = addressPanelY(if (fromTop) top else null, above, minimum, panel.height, edge).toFloat()
                }
            }
        }, contentAlignment = Alignment.TopCenter) {
            val margin = when { home -> 0.dp; wide && floating && source != InputSource.HOME -> 0.dp; floating -> 10.dp; source == InputSource.HOME -> 12.dp; else -> 0.dp }
            val radius = when { wide -> 22.dp; margin > 0.dp -> 26.dp; else -> 0.dp }
            val width = when {
                home -> 564.dp
                floating && !wide -> (ToolbarFit.MAX_FLOATING_DP - 20).dp
                source == InputSource.HOME -> 580.dp
                wide && focusWidthDp != null -> maxOf(TabletInputMinDp.dp, focusWidthDp.dp)
                wide -> maxOf(608.dp, with(density) { (addressSlot?.width ?: 0f).toDp() })
                else -> 960.dp
            }
            val expansion = androidx.compose.animation.core.animateFloatAsState(
                if (!floating || home || searchShown) 1f else 0f, androidx.compose.animation.core.spring(.94f, 520f),
                label = "Address expansion")
            // The resting pill is hidden immediately. Keep its fill
            // continuous while the clip expands and the text appears.
            val frame = Modifier.padding(horizontal = margin)
                .then(if (floating) Modifier else Modifier.graphicsLayer { alpha = reveal })
                .widthIn(max = width).fillMaxWidth()
            val panelContent: @Composable () -> Unit = {
                val innerX = when { floating -> 0.dp; wide -> 4.dp; else -> 8.dp }
                val innerY = when { home -> 0.dp; wide -> 2.dp; floating -> 5.dp; else -> 4.dp }
                Column(Modifier.padding(horizontal = innerX, vertical = innerY),
                    verticalArrangement = if (fromTop && !above) Arrangement.Top else FromBottom) {
                    val input: @Composable () -> Unit = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val fieldHeight = when { home -> with(density) { addressSlot.height.toDp() }; wide -> 48.dp; floating -> 50.dp; else -> 56.dp }
                            val background = when {
                                home -> Modifier.browserGlass(CircleShape, popup = false)
                                    .background(if (toolbarGlass != null) Color.Transparent else fieldFill, CircleShape)
                                    .padding(horizontal = 8.dp)
                                floating -> Modifier.dockExpansion(addressSlot, expansion,
                                    if (toolbarGlass != null) Color.Transparent else fieldFill)
                                    .browserGlass(CircleShape, popup = false)
                                capsule -> Modifier
                                else -> Modifier.background(if (wide) colors.surface else colors.surfaceContainerHighest, CircleShape)
                            }
                            val contentFade = if (floating && !home) Modifier.graphicsLayer {
                                alpha = reveal
                            } else Modifier
                            Row(Modifier.weight(1f).heightIn(min = fieldHeight).then(background).then(contentFade),
                                verticalAlignment = Alignment.CenterVertically) {
                                if (floating && currentEngine != null) {
                                    IconButton(onClick = { chooseEngine = !chooseEngine },
                                        modifier = Modifier.semantics {
                                            contentDescription = "切换搜索引擎"
                                            stateDescription = currentEngine.name
                                        }) { EngineBadge(currentEngine, compact = true) }
                                } else if (floating) {
                                    Icon(painterResource(Icons.drawable.ic_search), null,
                                        Modifier.padding(horizontal = 14.dp).size(20.dp), tint = colors.onSurfaceVariant)
                                } else IconButton(onClick = dismiss) { Icon(painterResource(Icons.drawable.ic_back), "取消") }
                                PrivateInput(privateMode) {
                                    BasicTextField(state = text, lineLimits = TextFieldLineLimits.SingleLine,
                                        modifier = Modifier.weight(1f).focusRequester(focus).semantics {
                                            if (error.isNotBlank()) describeError(error)
                                        },
                                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = inputInk),
                                        cursorBrush = SolidColor(colors.primary),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go, autoCorrectEnabled = false),
                                        onKeyboardAction = { submit() },
                                        decorator = { editor ->
                                            Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                                                if (text.text.isEmpty()) Text(if (privateMode) "无痕搜索或输入网址" else "搜索或输入网址",
                                                    color = inputInk.copy(alpha = .76f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                editor()
                                            }
                                        })
                                }
                                if (text.text.isNotEmpty()) ClearFieldButton("清空") {
                                    text.clearText()
                                    error = ""
                                    focus.requestFocus()
                                    keyboard?.show()
                                }
                                else if (!home) Spacer(Modifier.width(16.dp))
                                if (home) {
                                    val ready = text.text.isNotBlank()
                                    IconButton(onClick = { if (ready) submit() else dismiss() },
                                        enabled = text.composition == null) {
                                        if (ready) Icon(painterResource(Icons.drawable.ic_arrow), "前往")
                                        else Icon(painterResource(R.drawable.ic_close), "取消")
                                    }
                                }
                            }
                            if (floating && !home) {
                                val ready = text.text.isNotBlank()
                                val writing = text.composition != null
                                FloatingIcon(
                                    onClick = { if (ready) submit() else dismiss() },
                                    enabled = !writing, containerColor = fieldFill,
                                    modifier = Modifier.size(if (wide) 48.dp else 50.dp).graphicsLayer {
                                        val p = expansion.value.coerceIn(0f, 1f)
                                        compositingStrategy = CompositingStrategy.ModulateAlpha
                                        scaleX = .84f + .16f * p
                                        scaleY = scaleX
                                        alpha = p
                                    },
                                ) {
                                    if (ready) Icon(painterResource(Icons.drawable.ic_arrow), "前往")
                                    else Icon(painterResource(R.drawable.ic_close), "取消")
                                }
                            } else if (!home && wide) IconButton(onClick = ::submit, enabled = text.text.isNotBlank(),
                                colors = IconButtonDefaults.iconButtonColors(contentColor = colors.primary)) {
                                Icon(painterResource(Icons.drawable.ic_arrow), "前往", Modifier.size(21.dp))
                            } else if (!home) FilledIconButton(onClick = ::submit, enabled = text.text.isNotBlank(),
                                modifier = Modifier.size(48.dp)) {
                                Icon(painterResource(Icons.drawable.ic_arrow), "前往")
                            }
                        }
                    }
                    val choices: @Composable () -> Unit = {
                        if (error.isNotBlank()) Text(error, Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                            color = colors.error, style = MaterialTheme.typography.bodySmall)
                        if (catalog != null && (!floating || chooseEngine)) {
                            if (wide && !floating) HorizontalDivider(Modifier.padding(horizontal = 12.dp),
                                color = colors.outlineVariant.copy(alpha = .55f))
                            Row(Modifier.fillMaxWidth().padding(horizontal = if (wide) 6.dp else 0.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                if (terms != null) {
                                    TextButton(enabled = text.composition == null, onClick = {
                                        if (!showUrl) {
                                            draft = text.text.toString()
                                            draftSelection = text.selection
                                        }
                                        text.edit {
                                            replace(0, length, if (showUrl) draft else address)
                                            selection = if (showUrl) draftSelection else TextRange(0, address.length)
                                        }
                                        showUrl = !showUrl
                                        focus.requestFocus()
                                    }) { Text(if (showUrl) "搜索词" else "网址") }
                                }
                                if (showUrl) {
                                    val context = androidx.compose.ui.platform.LocalContext.current
                                    TextButton(onClick = {
                                        context.getSystemService(android.content.ClipboardManager::class.java)
                                            ?.setPrimaryClip(android.content.ClipData.newPlainText("网址", address))
                                    }) { Text("复制原网址") }
                                } else Box(Modifier.weight(1f)) {
                                    EngineStrip(catalog, current, wide) {
                                        overrideEngine = it
                                        chooseEngine = false
                                        error = ""
                                        focus.requestFocus()
                                        keyboard?.show()
                                    }
                                }
                                if (!showUrl && openSettings != null) {
                                    IconButton(onClick = {
                                        restoreSelection = text.selection
                                        keyboard?.hide()
                                        manager.clearFocus(force = true)
                                        openSettings()
                                    }) {
                                        Icon(painterResource(R.drawable.ic_settings), "搜索设置",
                                            Modifier.size(21.dp), tint = colors.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                    CompositionLocalProvider(
                        LocalGlassSource provides toolbarGlass,
                        silverpoetry.rainium.design.LocalPageInk provides inputInk,
                        LocalContentColor provides inputInk,
                    ) { input() }
                    if (!floating) choices()
                    else if (chooseEngine || error.isNotBlank()) {
                        Surface(Modifier.fillMaxWidth().padding(vertical = 5.dp).browserGlass(RoundedCornerShape(24.dp)),
                            color = if (hasGlass) Color.Transparent else colors.surface, contentColor = colors.onSurface,
                            shape = RoundedCornerShape(24.dp)) {
                            Column(Modifier.padding(6.dp)) { choices() }
                        }
                    }
                    if (!chooseEngine && (matches.isNotEmpty() || saved.isNotEmpty() ||
                        visits.isNotEmpty() || suggestions.isNotEmpty())) {
                        val results = if (!floating) Modifier else Modifier.padding(vertical = 5.dp)
                            .browserGlass(RoundedCornerShape(24.dp)).clip(RoundedCornerShape(24.dp))
                            .background(if (hasGlass) Color.Transparent else colors.surface).padding(vertical = 6.dp)
                        val resultScroll = rememberLazyListState()
                        LazyColumn(state = resultScroll,
                            modifier = Modifier.scrollSemantics(resultScroll).weight(1f, fill = false).heightIn(max = 300.dp).then(results)) {
                            items(suggestions, key = { "suggestion-" + it }, contentType = { "suggestion" }) { term ->
                                Row(Modifier.fillMaxWidth().clickable {
                                    val engine = catalog?.engines?.firstOrNull { it.id == current }
                                    if (engine != null && navigate(engine.search(term))) dismiss()
                                    else error = "搜索引擎不可用"
                                }.readOnlyLabel(term, suggestionLabel).heightIn(min = 48.dp).padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Icon(painterResource(Icons.drawable.ic_search), null, Modifier.size(20.dp))
                                    Text(term, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(suggestionLabel, style = MaterialTheme.typography.labelSmall,
                                        color = colors.onSurfaceVariant)
                                }
                            }
                            items(matches, key = { it.id.value }, contentType = { "tab" }) { tab ->
                                val origin = state.origins[tab.id]
                                val host = origin?.label.orEmpty()
                                val title = state.titles[tab.id].orEmpty().ifBlank { host }
                                Row(Modifier.fillMaxWidth().clickable(onClickLabel = "切换") {
                                    browser.selectDocument(tab.id)
                                    dismiss()
                                }.readOnlyLabel(title, host).padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    OriginIcon(origin, Modifier.size(24.dp)) {
                                        Icon(painterResource(R.drawable.ic_grid), null, tint = colors.primary)
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text(title,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (host.isNotBlank()) Text(host, style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text("切换", style = MaterialTheme.typography.labelLarge, color = colors.primary)
                                }
                            }
                            items(saved, key = { "bookmark-" + it.id }, contentType = { "bookmark" }) { row ->
                                BookmarkRow(row.value, {
                                    if (navigate(row.value.url)) dismiss() else error = "无法打开此网址"
                                }, suggestion = true)
                            }
                            items(visits, key = { "visit-" + it.id }, contentType = { "visit" }) { visit ->
                                VisitRow(visit, {
                                    if (navigate(visit.url)) dismiss() else error = "无法打开此网址"
                                })
                            }
                        }
                    }
                }
            }
            if (floating) {
                // A transparent Surface still clips at the editor's rectangular bounds.
                // Each floating control owns its outline and draws its shadow outside it.
                Box(frame, propagateMinConstraints = true) {
                    CompositionLocalProvider(LocalContentColor provides colors.onSurface, content = panelContent)
                }
            } else {
                val shape = RoundedCornerShape(radius)
                Surface(frame.then(if (hasGlass) Modifier.browserGlass(shape) else Modifier),
                    shape = shape, contentColor = colors.onSurface, color = when {
                        hasGlass -> Color.Transparent
                        wide -> colors.surface
                        else -> colors.surfaceContainerLow
                    }, shadowElevation = when { hasGlass -> 0.dp; wide -> 3.dp; fromTop -> 6.dp; else -> 0.dp },
                    content = panelContent)
            }
        }
    }
    LaunchedEffect(settingsOpen) {
        if (!settingsOpen) {
            focus.requestFocus()
            restoreSelection?.let { previous ->
                text.edit { selection = previous }
                restoreSelection = null
                keyboard?.show()
            }
        }
    }
}

/** Changing width changes placement only, preserving the editor and its input connection. */
private object FromBottom : Arrangement.Vertical {
    override fun Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        var bottom = totalSize
        for (i in sizes.indices) {
            bottom -= sizes[i]
            outPositions[i] = bottom
        }
    }
}

@Composable
private fun EngineStrip(catalog: SearchCatalog, selected: String?, wide: Boolean, choose: (String) -> Unit) {
    val chip: @Composable (Engine) -> Unit = { engine ->
        val active = selected == engine.id
        val colors = MaterialTheme.colorScheme
        Box(Modifier.heightIn(min = 48.dp).clip(CircleShape)
            .selectable(active, role = Role.RadioButton) { choose(engine.id) },
            contentAlignment = Alignment.Center) {
            Row(Modifier.background(when {
                active -> colors.secondaryContainer
                wide -> androidx.compose.ui.graphics.Color.Transparent
                else -> colors.surfaceContainerHigh
            }, CircleShape)
                .padding(start = 8.dp, end = 12.dp, top = if (wide) 4.dp else 6.dp,
                    bottom = if (wide) 4.dp else 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                EngineBadge(engine, compact = true)
                Text(engine.name, Modifier.widthIn(max = 148.dp),
                    color = if (active) colors.onSecondaryContainer else colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    if (catalog.engines.size <= 3) {
        Row(Modifier.fillMaxWidth().browserHorizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            catalog.engines.forEach { chip(it) }
        }
    } else {
        val start = catalog.engines.indexOfFirst { it.id == selected }.coerceAtLeast(0)
        val engines = rememberLazyListState(initialFirstVisibleItemIndex = start)
        LazyRow(Modifier.fillMaxWidth().scrollSemantics(engines), state = engines,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(catalog.engines, key = { it.id }) { chip(it) }
        }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun PrivateInput(enabled: Boolean, content: @Composable () -> Unit) {
    if (!enabled) return content()
    val interceptor = remember {
        PlatformTextInputInterceptor { request, next ->
            next.startInputMethod(PlatformTextInputMethodRequest { info ->
                request.createInputConnection(info).also {
                    info.imeOptions = info.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                }
            })
        }
    }
    InterceptPlatformTextInput(interceptor, content)
}
