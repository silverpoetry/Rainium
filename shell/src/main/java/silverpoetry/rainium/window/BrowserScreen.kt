package silverpoetry.rainium.window

import silverpoetry.rainium.design.LocalWallpaperInk
import silverpoetry.rainium.design.LocalPageInk
import silverpoetry.rainium.design.browserVerticalScroll
import silverpoetry.rainium.design.BrowserButton
import silverpoetry.rainium.design.BrowserField
import silverpoetry.rainium.design.BrowserMessage
import silverpoetry.rainium.design.MessageClose
import silverpoetry.rainium.design.MessageAction

import silverpoetry.rainium.design.BrowserDialog
import silverpoetry.rainium.design.BrowserStyle
import silverpoetry.rainium.design.ToolbarPopupAnchor
import silverpoetry.rainium.design.rememberToolbarPopupAnchor
import silverpoetry.rainium.design.LocalGlassSource
import silverpoetry.rainium.design.glassSource
import silverpoetry.rainium.design.rememberGlassSource
import silverpoetry.rainium.design.supportsGlass
import silverpoetry.rainium.platform.BrowserViewport
import androidx.activity.compose.BackHandler
import androidx.compose.animation.togetherWith
import androidx.core.view.WindowCompat
import silverpoetry.rainium.design.applySystemBarAppearance
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.boundsInRoot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.zIndex
import android.view.MotionEvent
import androidx.compose.ui.input.pointer.motionEventSpy
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.platform.HomeImages
import silverpoetry.rainium.browser.BrowserCommand.*
import silverpoetry.rainium.feature.search.SearchModel
import silverpoetry.rainium.feature.search.SearchSettings
import silverpoetry.rainium.search.*

private enum class BottomNotice { COPY, PERMISSION, DESKTOP_HELP, APP_LINK, NETWORK, UNDO, DOWNLOAD, EXTENSION, SESSION, UPDATE, STORE_UPDATES }

// Keep the exiting page bound to its own model. A second tap can open another editor
// before the first exit finishes, even when both edit the same physical toolbar.
private class ToolbarDestination(
    val initial: Toolbar,
    val section: ToolbarSection,
    val gap: Int = -1,
) {
    var visible by mutableStateOf(true)
}

/** Single-use launch snapshot. Never pre-populate a second profile or a later import. */
class FirstLayout(val home: HomeLayout, val bars: Map<ToolbarKind, Toolbar>)

@Composable
fun BrowserScreen(browser: BrowserViewport, state: WindowState, catalog: SearchCatalog?, exit: () -> Unit,
    actions: BrowserActions, homeStore: HomeImages? = null, toolbarStore: ToolbarStore? = null, playerWindow: android.view.Window? = null,
    searchModel: SearchModel? = null, overlays: @Composable () -> Unit = {},
    publishMedia: ((silverpoetry.rainium.platform.MediaPlaybackState?) -> Unit)? = null,
    initial: FirstLayout? = null) {
    val followSystem = actions.options[Option.SYSTEM_ZOOM]
    val systemZoom = silverpoetry.rainium.browser.PageReading.systemZoom(
        androidx.compose.ui.platform.LocalConfiguration.current.fontScale)
    // The first local home may precede the native tab. Recheck when it binds, never on a scroll.
    LaunchedEffect(browser, followSystem, systemZoom, state.selected?.id) {
        if (followSystem && state.selected != null && browser.defaultZoom() != systemZoom)
            browser.setDefaultZoom(systemZoom)
    }
    val visibleMode = actions.overviewMode ?: state.selected?.mode
    val icons = if (visibleMode == BrowsingMode.REGULAR) browser.icons else null
    CompositionLocalProvider(
        silverpoetry.rainium.design.LocalLiquidGlass provides
            (actions.options[Option.LIQUID_BAR] && actions.options[Option.DOCK_BLUR]),
        silverpoetry.rainium.design.LocalGlassSoftness provides (actions.options.glassSoftness / 100f),
        LocalSiteIcons provides icons,
        LocalShortcutStore provides homeStore.takeIf { visibleMode == BrowsingMode.REGULAR ||
            visibleMode == BrowsingMode.PRIVATE && actions.options[Option.PRIVATE_SITES] },
    ) {
        BrowserStyle(actions.options[Option.MIUIX], PrivateBrowserColors.takeIf { visibleMode == BrowsingMode.PRIVATE },
            popupBlur = actions.options[Option.DOCK_BLUR]) {
            BoxWithConstraints(Modifier.fillMaxSize().scrollPerformance(playerWindow).navigationSwipes(actions)) {
                val window = WindowLayout.resolve(maxWidth.value, maxHeight.value, actions.options::get)
                WindowContent(browser, state, catalog, exit, actions, homeStore, toolbarStore, playerWindow,
                    searchModel, publishMedia, window, androidx.compose.ui.unit.DpSize(maxWidth, maxHeight), initial)
            }
            // Activity requests (including uploads and diagnostics) inherit the same
            // palette and privacy scope even when they create an Android window.
            overlays()
        }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun WindowContent(browser: BrowserViewport, state: WindowState, catalog: SearchCatalog?, exit: () -> Unit,
    actions: BrowserActions, homeStore: HomeImages?, toolbarStore: ToolbarStore?, playerWindow: android.view.Window?,
    searchModel: SearchModel?, publishMedia: ((silverpoetry.rainium.platform.MediaPlaybackState?) -> Unit)?,
    window: WindowLayout, frame: androidx.compose.ui.unit.DpSize, initial: FirstLayout?) {
    val previews = remember(browser) { TabPreviews() }
    SideEffect { previews.update(state) }
    val commands = remember(state, browser, actions.options.privateVisibility) { actions.context() }
    val online = browser.policy.online
    var preferencesOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var guideOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(actions.showExtensionSettings) {
        if (actions.showExtensionSettings && actions.regularPage) preferencesOpen = true
    }
    var scanning by remember(state.selected, state.home) { mutableStateOf(false) }
    var layout by remember(homeStore) { mutableStateOf(initial?.home) }
    // Bind the saved layout, never an editor draft or the filtered list shown in private mode.
    val savedSites = layout?.sites
    LaunchedEffect(browser.icons, savedSites) {
        if (savedSites != null) browser.icons?.homeSites(savedSites)
    }
    var homeEdit by remember(state.selected, state.home, homeStore) { mutableStateOf<HomeEditSession?>(null) }
    var editError by remember(state.selected) { mutableStateOf(false) }
    var readFailed by remember { mutableStateOf(false) }
    val bars = remember(toolbarStore) {
        mutableStateMapOf<ToolbarKind, Toolbar>().apply { initial?.let { putAll(it.bars) } }
    }
    var barPage by remember(browser, state.selected?.mode) { mutableStateOf<ToolbarDestination?>(null) }
    val editingBar = barPage?.visible == true
    var writingBar by remember(toolbarStore) { mutableStateOf(false) }
    var barError by remember(toolbarStore) { mutableStateOf<String?>(null) }
    var toolbarLoaded by remember(toolbarStore) { mutableStateOf(initial != null || toolbarStore == null) }
    // Opening settings from the engine strip keeps this tab's editor and its unsent draft alive.
    var engineSettings by remember(browser, state.selected, actions.panel, actions.sharedText) { mutableStateOf(false) }
    val searchSettingsOpen = searchModel != null && (engineSettings || actions.panel == SEARCH_SETTINGS)
    val configure = preferencesOpen || guideOpen || searchSettingsOpen || editingBar || homeEdit != null
    val scope = rememberCoroutineScope()
    DisposableEffect(actions, configure) {
        actions.configuring = configure
        onDispose { actions.configuring = false }
    }
    val profileRevision = actions.profileRevision
    LaunchedEffect(profileRevision) {
        if (profileRevision > 0 && BackupSection.SEARCH in actions.changes && searchModel != null) {
            searchModel.state.first { !it.busy }
            searchModel.load()
        }
    }
    LaunchedEffect(toolbarStore, profileRevision) {
        if (profileRevision == 0 && initial != null) return@LaunchedEffect
        if (profileRevision > 0 && BackupSection.TOOLBARS !in actions.changes) return@LaunchedEffect
        if (toolbarStore != null) {
            // Read both modes off the UI thread, then publish the coherent layout in one turn.
            val loaded = withContext(Dispatchers.IO) {
                buildMap {
                    for (kind in ToolbarKind.entries) {
                        try {
                            put(kind, toolbarStore.read(kind))
                        } catch (_: IOException) {
                            // Keep the last known layout. Never overwrite unreadable preferences.
                        }
                    }
                }
            }
            bars.putAll(loaded)
            if (loaded.size != ToolbarKind.entries.size) {
                barError = "部分工具栏设置读取失败，原有配置已保留"
            }
        }
        toolbarLoaded = true
    }
    fun savePreference(next: Toolbar) {
        if (toolbarStore == null || writingBar) return
        writingBar = true
        barError = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) { toolbarStore.write(next) }
                bars.putAll(next.placements())
            } catch (_: IOException) {
                barError = "保存失败，原设置已保留"
            } finally { writingBar = false }
        }
    }
    LaunchedEffect(homeStore, profileRevision) {
        if (profileRevision == 0 && initial != null) return@LaunchedEffect
        if (profileRevision > 0 && BackupSection.HOME !in actions.changes) return@LaunchedEffect
        if (profileRevision > 0) homeStore?.releasePreview()
        if (homeStore != null && online) {
            try {
                layout = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { homeStore.read() }
                readFailed = false
            } catch (_: java.io.IOException) { readFailed = true }
        }
    }
    val colors = MaterialTheme.colorScheme
    val mode = state.selected?.mode ?: BrowsingMode.REGULAR
    val choices = state.extensionActions
    val homePins = if (online && homeStore != null) {
        rememberHomePins(homeStore) { layout = it }.takeIf {
            mode == BrowsingMode.REGULAR && layout != null && homeEdit == null
        }
    } else null
    val mediaPublisher by rememberUpdatedState(publishMedia)
    val media = remember(browser) { WindowMedia { mediaPublisher?.invoke(it) } }
    var handoff by remember(browser, state.selected, state.video?.token) { mutableStateOf<VideoHandoff?>(null) }
    var documentPlayer by remember(browser, state.selected, state.video?.token) { mutableStateOf<silverpoetry.rainium.platform.VideoPresentation?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    fun playVideo(video: PageVideo) {
        if (video.transferable) handoff = browser.handoff(video)
        else documentPlayer = browser.documentPlayer(video)
        if (handoff == null && documentPlayer == null)
            android.widget.Toast.makeText(context, "视频已切换，请重新选择", android.widget.Toast.LENGTH_SHORT).show()
    }
    var requestedVideo by remember(state.selected, state.address) { mutableStateOf<PageVideo?>(null) }
    LaunchedEffect(requestedVideo, state.video) {
        val target = requestedVideo ?: return@LaunchedEffect
        if (target.token == state.video?.token) {
            requestedVideo = null
            playVideo(state.video ?: return@LaunchedEffect)
        }
    }
    var smallPlayer by remember(browser, state.selected, state.video?.token) { mutableStateOf(false) }
    var triedVideo by remember(browser, state.selected, state.video?.token) { mutableStateOf(false) }
    val canTake = mode == BrowsingMode.REGULAR && state.video?.candidateCount == 1 && actions.options[Option.VIDEO_ASSIST] &&
        actions.options[Option.AUTO_PLAYER] && !actions.menuOpen && !configure && !state.home && state.failure == null &&
        actions.panel == null && state.webChoice == null && state.repost == null
    LaunchedEffect(state.selected, state.video?.token, state.video?.paused, state.video?.transferable, canTake) {
        val video = state.video ?: return@LaunchedEffect
        if (canTake && !triedVideo && !video.paused && video.externalOrigin == null && documentPlayer == null &&
            !video.playerOnly && handoff == null) {
            triedVideo = true
            playVideo(video)
        }
    }
    // Web fullscreen and the independent player share one window. A handoff
    // between them must not briefly restore the navigation bar.
    val darkSystemTheme = androidx.compose.foundation.isSystemInDarkTheme()
    val automaticDark = actions.options[Option.AUTO_DARK]
    LaunchedEffect(browser, darkSystemTheme, automaticDark) {
        browser.webAppearance(WebAppearance(darkSystemTheme, automaticDark))
    }
    val playerCoversPage = documentPlayer != null || handoff != null && !smallPlayer
    val immersivePlayer = state.fullscreen || playerCoversPage
    // Keep the existing tab's viewport behind the player. A rotation or PiP
    // bounds change belongs to the player, never to the page underneath.
    val frozen = remember(browser, state.selected, playerCoversPage) {
        if (playerCoversPage && browser.view.width > 0 && browser.view.height > 0)
            androidx.compose.ui.unit.IntSize(browser.view.width, browser.view.height) else null
    }
    // Restoring the bars is asynchronous. Let the original pane survive the
    // intervening edge-to-edge layout so the site never sees a resize pulse.
    var retained by remember(browser, state.selected) { mutableStateOf<androidx.compose.ui.unit.IntSize?>(null) }
    var priorBars by remember(browser, state.selected) { mutableIntStateOf(0) }
    val pageSize = frozen ?: retained
    LaunchedEffect(browser, state.selected, playerCoversPage) {
        if (frozen != null) {
            retained = frozen
        } else if (retained != null) {
            val decor = playerWindow?.decorView
            if (priorBars != 0 && decor != null && !state.fullscreen) {
                val start = withFrameNanos { it }
                while (androidx.core.view.ViewCompat.getRootWindowInsets(decor)?.isVisible(priorBars) == false) {
                    if (withFrameNanos { it } - start >= 500_000_000L) break
                }
                withFrameNanos { }
            }
            retained = null
        }
    }
    if (playerWindow != null && immersivePlayer) {
        DisposableEffect(playerWindow) {
            val decor = playerWindow.decorView
            val controller = WindowCompat.getInsetsController(playerWindow, decor)
            val previous = controller.systemBarsBehavior
            val bars = WindowInsetsCompat.Type.systemBars()
            val oldInsets = androidx.core.view.ViewCompat.getRootWindowInsets(decor)
            val restore = listOf(WindowInsetsCompat.Type.statusBars(), WindowInsetsCompat.Type.navigationBars())
                .filter { oldInsets?.isVisible(it) != false }.fold(0, Int::or)
            priorBars = restore
            fun hide() {
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(bars)
            }
            val focusListener = android.view.ViewTreeObserver.OnWindowFocusChangeListener { if (it) hide() }
            decor.viewTreeObserver.addOnWindowFocusChangeListener(focusListener)
            hide()
            onDispose {
                if (decor.viewTreeObserver.isAlive) decor.viewTreeObserver.removeOnWindowFocusChangeListener(focusListener)
                controller.systemBarsBehavior = previous
                if (restore != 0) controller.show(restore)
            }
        }
    }
    val preparing = !state.home && state.awaitingFirstFrame && state.failure == null
    val fromHome = remember(state.selected, state.home || preparing) { state.home }
    val homeVisible = state.home || preparing && fromHome
    val scannerVisible = scanning && state.home
    val backdropUpdates = remember(browser, state.selected, state.documentEpoch) {
        kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)
    }
    val certificate = state.certificateWarning
    val panel = actions.panel
    val inLibrary = panel == HISTORY || panel == BOOKMARKS
    val inDownloads = panel == DOWNLOADS
    val rendering = windowRendering()
    val started = rendering.started
    val launcher = (context as? android.app.Activity)?.intent?.action == android.content.Intent.ACTION_MAIN
    val regular = state.selected?.mode == BrowsingMode.REGULAR
    LaunchedEffect(online, started, regular, launcher, state.fullscreen, layout != null, readFailed) {
        if (!regular) guideOpen = false
        else if (online && started && launcher && actions.needsIntroduction && !state.fullscreen &&
            !configure && panel == null && (homeStore == null || layout != null || readFailed)) {
            guideOpen = true
        }
    }
    val guideMotion = rememberPageMotion(guideOpen && regular)
    val settingsMotion = rememberPageMotion(preferencesOpen)
    val downloadsMotion = rememberPageMotion(inDownloads)
    val libraryMotion = rememberPageMotion(inLibrary)
    LaunchedEffect(state.selected) { actions.forgetDetachedLibrary(state.selected) }
    val canShowLibrary = inLibrary && actions.library.owner == state.selected && commands.enabled(checkNotNull(panel))
    val scanMotion = rememberPageMotion(scannerVisible)
    val searchMotion = rememberPageMotion(searchSettingsOpen)
    val toolbarMotion = rememberPageMotion(editingBar)
    val document = if (panel == OPEN_FILE) rememberDocumentRoute(actions.document) else null
    // Capture the live tab before the overview enters. Its busy flag also flips
    // before selecting a returning tab, so the first exit frame is never blank.
    val overview = if (panel == TABS) remember(browser) { OverviewPresentation(actions.gestures.pull) } else null
    val guideRendering = rendering.behind(searchSettingsOpen, searchMotion, colors.surfaceContainerLow)
    val settingsRendering = guideRendering
        .behind(guideOpen && regular, guideMotion, colors.surfaceContainerLow)
        .behind(editingBar && toolbarStore != null, toolbarMotion, colors.surfaceContainerLow)
    val contentRendering = settingsRendering
        .behind(preferencesOpen, settingsMotion, colors.surfaceContainerLow)
        .behind(inDownloads, downloadsMotion, collectionPaper())
        .behind(canShowLibrary, libraryMotion, collectionPaper())
        .behind(document != null, document?.motion, colors.surface)
        .behind(overview != null, overview?.busy?.value == false, overviewPaper())
        .behind(scannerVisible, scanMotion, colors.surfaceContainerLow)
    val liveCard = overview?.liveCard?.takeIf { it.matches(state) }
    // Change icon contrast as the home takes over, not on disposal of the grid.
    // Focus and semantics continue to belong to the overview until dismissal.
    val plainBars = contentRendering.obscured && !(state.home && overview?.homeBars == true)
    val samplePage = contentRendering.canSample
    val viewport = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
    val tabletWindow = window.tablet
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    // A single window owns the physical surface. Safe insets constrain controls
    // and document layout independently of the compositor's paint bounds.
    val gestureNavigation = WindowInsets.tappableElement.getBottom(LocalDensity.current) == 0
    // A hidden gesture indicator may leave zero system inset even on a rounded screen.
    // Share one floor between the controls and web hit testing, including during collapse.
    val dockInsets = if (gestureNavigation && window.floating && !tabletWindow) {
        val view = androidx.compose.ui.platform.LocalView.current
        val config = androidx.compose.ui.platform.LocalConfiguration.current
        val density = LocalDensity.current
        val floor = remember(view, config, density, insets.getBottom(density)) {
            val root = view.rootWindowInsets
            val radius = if (android.os.Build.VERSION.SDK_INT >= 31 && root != null) maxOf(
                root.getRoundedCorner(android.view.RoundedCorner.POSITION_BOTTOM_LEFT)?.radius ?: 0,
                root.getRoundedCorner(android.view.RoundedCorner.POSITION_BOTTOM_RIGHT)?.radius ?: 0
            ) else 0
            // A quarter circle cuts (1 - 1/sqrt(2)) of the excess radius on each axis.
            with(density) { (8.dp + (radius.toDp() - 24.dp) * .293f).coerceIn(12.dp, 24.dp) }
        }
        insets.union(WindowInsets(bottom = floor))
    } else insets
    val gestureInset = if (gestureNavigation) dockInsets.getBottom(LocalDensity.current) else 0
    val dockDepth = if (window.floating) with(LocalDensity.current) { NavigationRowHeight.roundToPx() } else 0
    // Only the web document opts in. Home, menus, overview and all native
    // destinations always own their full-window backgrounds.
    val webUnderlay = online && actions.options[Option.WEB_TOP_UNDERLAY] &&
        (!tabletWindow || window.floatingTop)
    val sampleEdges = (online || window.floating) &&
        !immersivePlayer && certificate == null
    val edge = pageEdge(browser, state, sampleEdges, samplePage, viewport, backdropUpdates)
    // Never paint another document behind a newly published address. A new
    // surface has no useful pixels until its first compositor acknowledgement.
    // Carry only a tone within the current mode, never a bitmap or previous URL.
    var lastEdge by remember(browser, mode) { mutableStateOf<Color?>(null) }
    val enteringTab = preparing && !fromHome && certificate == null
    if (!enteringTab) SideEffect { lastEdge = edge?.top }
    val launchTone = if (enteringTab && webUnderlay)
        lastEdge ?: colors.surfaceVariant
    else null
    val orientation = androidx.compose.ui.platform.LocalLayoutDirection.current
    val toolbarWidth = with(LocalDensity.current) {
        (frame.width.roundToPx() - insets.getLeft(this, orientation) - insets.getRight(this, orientation))
            .coerceAtLeast(0).toDp().value.toInt()
    }
    val barMode = actions.overviewMode ?: mode
    val blankStart = mode == BrowsingMode.REGULAR && homeEdit == null &&
        actions.options.startPage == silverpoetry.rainium.browser.StartPage.BLANK
    val homeWallpaper = if (blankStart) null else (homeEdit?.framing ?: (homeEdit?.draft ?: layout)?.style?.wallpaper(
        mode == BrowsingMode.PRIVATE || homeEdit?.framingPrivate == true))?.forAppearance(darkSystemTheme)
    val homeBackdropStyle = homeWallpaper ?: WallpaperStyle()
    val customPicture = online && homeVisible && homeBackdropStyle.picture != null
    val wallpaperSize = remember(viewport) {
        WallpaperSize(viewport.width.coerceAtLeast(1), viewport.height.coerceAtLeast(1)).bucket()
    }
    val decoded = rememberWallpaper(homeStore, homeBackdropStyle, if (customPicture) wallpaperSize else null,
        if (customPicture) homeEdit?.image(homeBackdropStyle) else null)
    val statusPhoto = homeEdit?.framingImage ?: decoded.image
    val inset = WindowInsets.statusBars.getTop(LocalDensity.current)
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    val darkPhotoIcons = remember(statusPhoto, homeBackdropStyle, viewport, inset, rtl) {
        statusPhoto?.useDarkStatusIcons(homeBackdropStyle, viewport, inset, rtl)
    }
    val darkHomeInk = when {
        !homeVisible -> null
        blankStart -> colors.surface.luminance() >= .179f
        else -> homeWallpaper?.solidInk?.let { it != Color.White }
    }
    val darkStatusIcons = when {
        immersivePlayer || scannerVisible -> false
        plainBars || certificate != null -> !darkSystemTheme && barMode != BrowsingMode.PRIVATE
        launchTone != null -> launchTone.luminance() >= .179f
        darkHomeInk != null -> darkHomeInk
        homeVisible && darkPhotoIcons != null -> darkPhotoIcons
        homeEdit != null -> false
        window.floatingTop && homeVisible -> false
        !homeVisible && (!webUnderlay || state.extensionManager || state.failure != null ||
            state.networkFailure?.replacePage == true) -> colors.surface.luminance() >= .179f
        tabletWindow && edge?.top != null -> edge.darkIcons == true
        tabletWindow && mode == BrowsingMode.PRIVATE -> false
        tabletWindow -> !darkSystemTheme
        homeVisible -> false
        else -> edge?.darkIcons ?: if (state.failure != null) !darkSystemTheme && mode != BrowsingMode.PRIVATE else true
    }
    val darkNavigationIcons = when {
        immersivePlayer || scannerVisible -> false
        !plainBars && darkHomeInk != null -> darkHomeInk
        !plainBars && window.floating && homeVisible -> false
        !plainBars && (window.floating || tabletWindow) && edge?.bottom != null -> edge.bottom.luminance() >= .179f
        else -> !darkSystemTheme && barMode != BrowsingMode.PRIVATE
    }
    DisposableEffect(playerWindow, started, immersivePlayer, darkStatusIcons, darkNavigationIcons) {
        if (started) playerWindow?.applySystemBarAppearance(darkStatusIcons, darkNavigationIcons)
        onDispose { }
    }
    var opening by remember(browser, state.selected) { mutableStateOf<String?>(null) }
    val navigate: (String) -> Boolean = { url ->
        when {
            !browser.policy.accepts(url) -> false
            opening != null -> false
            else -> { opening = url; true }
        }
    }
    val ime = WindowInsets.ime
    val imeVisible = WindowInsets.isImeVisible
    val imeTarget = WindowInsets.imeAnimationTarget
    val density = LocalDensity.current
    val imeHasHeight by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    // Let navigation and keyboard dismissal overlap. A cold engine can still
    // yield at its own preparation boundaries; a ready one starts immediately.
    LaunchedEffect(opening, state.selected) {
        val url = opening ?: return@LaunchedEffect
        if (opening == url && !browser.navigate(url)) {
            android.widget.Toast.makeText(browser.view.context, "无法打开此网址", android.widget.Toast.LENGTH_SHORT).show()
        }
        opening = null
    }
    BackHandler {
        if (opening != null) opening = null
        else if (actions.showingPrompt()) return@BackHandler
        else if (actions.menuOpen) actions.backMenu()
        else if (state.webSelection != null && actions.panel == null) state.webSelection?.dismiss()
        else if (!actions.returnToCaller() && !actions.run(BACK)) exit()
    }
    val homeMotion = if (overview == null) Modifier else
        Modifier.movingHome(liveCard, overview.motion.progress, previews)
    Surface(modifier = Modifier.fillMaxSize().then(homeMotion).renderContent(contentRendering).then(
        if (contentRendering.obscured)
            Modifier.clearAndSetSemantics {}.focusProperties { canFocus = false } else Modifier),
        color = if (immersivePlayer) androidx.compose.ui.graphics.Color.Black else colors.surface) {
        // Measure the pane before the editor exists. Waiting for the editor's
        // first layout would briefly use the root origin in an offset window.
        var paneOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
        Box(Modifier.fillMaxSize().onGloballyPositioned { paneOrigin = it.positionInRoot() }) {
            val wide = window.tablet
            val menuAnchor = rememberToolbarPopupAnchor()
            val kind = window.kind
            val defaultBar = remember(kind) { Toolbar.standard(kind) }
            val bar = bars[kind] ?: defaultBar
            val editor = homeEdit
            val homeCommands = if (editor != null && homeStore != null) {
                rememberHomeEditCommands(editor, homeStore, { layout = it; homeEdit = null }, { homeEdit = null })
            } else null
            val transparentTools = homeCommands != null
            val displayed = editor?.draft ?: layout
            val privateWallpaper = mode == BrowsingMode.PRIVATE || editor?.framingPrivate == true
            val style = homeWallpaper ?: WallpaperStyle()
            val picture = decoded.image
            val homeReady = layout != null || readFailed || homeStore == null || !online
            val homeImageReady = decoded.ready
            val homeContentReady = homeReady && homeImageReady && toolbarLoaded
            // Retain only an identity in the preview cache, never a wallpaper or layout.
            val homeIdentity = remember(blankStart, displayed, picture, style.solid, window.kind, actions.options[Option.HOME_EDIT],
                actions.options[Option.HOME_EDIT_LEFT]) { Any() }
            SideEffect { previews.homeLayout = homeIdentity }
            if (overview != null) {
                val home = state.selected.takeIf { state.home && homeContentReady && contentRendering.active }
                LaunchedEffect(overview, home) {
                    overview.presentedHome = null
                    if (home != null) {
                        // Let the wallpaper and its glass layer draw behind the still-opaque grid.
                        withFrameNanos { }
                        overview.presentedHome = home
                    }
                }
            }
            val arrival = rememberTabArrival(actions, state, homeContentReady)
            val rootView = androidx.compose.ui.platform.LocalView.current
            // A tab can lose focus without ever entering the overview (external links,
            // hardware shortcuts and the tablet strip). Never wake a renderer for its card.
            val canPrepareCard = samplePage && !actions.options[Option.TAB_LIST] &&
                state.selected?.mode == BrowsingMode.REGULAR && !state.showProgress &&
                (!state.home || homeContentReady) && !immersivePlayer && state.video == null &&
                state.webChoice == null && state.repost == null && state.extensionPanel == null &&
                !actions.menuOpen && actions.panel == null && editor == null && !configure &&
                !imeVisible && !imeHasHeight && opening == null && state.connection != Connection.DANGEROUS
            LaunchedEffect(browser, canPrepareCard, state.selected, state.documentEpoch,
                state.address, state.appearanceRevision, homeIdentity) {
                if (canPrepareCard) {
                    kotlinx.coroutines.delay(500)
                    previews.capture(state, browser, playerWindow, rootView, warm = true)
                }
            }
            val wallpaper = editor?.framingImage ?: picture
            val groupedTop = window.floatingTop
            val showTabs = !groupedTop || commands.modeTabs.size > 1
            val fit = remember(bar, toolbarWidth, choices, window.floating, groupedTop) {
                ToolbarFit.measure(bar, toolbarWidth, choices, window.floating, groupedTop)
            }
            // The button that received the tap supplies the glass transform's bounds.
            val pinAnchors = if (menuAnchor != null && fit.pinned.isNotEmpty()) {
                fit.pinned.associate { item ->
                    item.id to key(item.id) { rememberToolbarPopupAnchor() }
                }
            } else emptyMap()
            val homeInput = actions.panel == HOME_SEARCH
            val addressInput = online && actions.panel == ADDRESS
            val finding = actions.panel == FIND
            val editing = homeInput || addressInput
            // isImeVisible flips at the start of dismissal, while the keyboard still has height.
            var settling by remember { mutableStateOf(false) }
            LaunchedEffect(editing) {
                if (editing) settling = true
                else if (settling) {
                    snapshotFlow { ime.getBottom(density) }.first { it == 0 }
                    settling = false
                }
            }
            var homeSlot by remember(state.selected) { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
            var barY by remember { mutableFloatStateOf(0f) }
            var addressSlot by remember(wide, state.selected, viewport) { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
            val hideActions = !wide || fit.tabletBar?.let { it.editingWidth < TabletInputMinDp } == true
            val barAnchor = Modifier.onGloballyPositioned { barY = it.positionInRoot().y }.then(
                // Fade as a single unit before the grid begins to crop the bottom
                // of the live home. Tablet previews retain the top controls.
                if (fit.floating && !wide && liveCard != null) Modifier.graphicsLayer {
                    alpha = (1f - overview.motion.progress.value / .18f).coerceIn(0f, 1f)
                } else Modifier
            )
                .alpha(if (addressInput && hideActions) 0f else 1f)
            val slotAnchor = if (!wide && !fit.floating) Modifier else Modifier.onGloballyPositioned {
                addressSlot = it.boundsInRoot()
            }.alpha(if (addressInput) 0f else 1f)
            val showBars = !state.fullscreen && !playerCoversPage
            // Keep HTML responsive to the keyboard without turning browser chrome into an IME accessory.
            // Follow visibility at the start and the animated inset at the end of dismissal.
            val webIme = !homeVisible && !editing && !settling && (imeVisible || imeHasHeight)
            val dock = fit.floating && homeCommands == null
            // The cover can outlive a navigation request. Use the actual document
            // state for viewport geometry, independently of wallpaper transitions.
            val dockWeb = dock && showBars && !state.home && !state.awaitingFirstFrame &&
                state.certificateWarning == null && state.failure == null
            // Keep the initial layout and later paints on the same safe viewport.
            val gestureWeb = (dock || wide) && showBars && gestureNavigation
            val safeBottom = if (gestureWeb) gestureInset else 0
            // Layout and hit testing end above the controls. The underlying
            // scrolling layer paints through the reserved band, even on first load.
            val nativeInset = when {
                !showBars || webIme -> 0
                wide -> safeBottom
                dock -> safeBottom + dockDepth
                else -> 0
            }
            val underlay = if (dock && !wide && !state.extensionManager) nativeInset else 0
            // Keep the backing and layout insets constant. A covered edge belongs
            // to the app window, never to the uninitialised tail of a SurfaceView.
            val extendBottom = nativeInset > 0 && (underlay == 0 || edge?.reserveBottom == true)
            val footerTone = (edge?.bottom ?: colors.surface).copy(alpha = 1f)
            val network = state.networkFailure
            val webWindow = webUnderlay && showBars && !state.extensionManager && certificate == null &&
                state.failure == null && network?.replacePage != true
            val backdrop = window.toolbarBackdrop(homeVisible, webWindow, extendBottom)
            // Share the footer decision with the painted strip. Keep the same motion
            // object so a late website bar can unwind a drag or a settling animation.
            val keepOpen = backdrop.holdsDockOpen(dock, edge)
            val movableBar = showBars && bar.autoHide && !state.home && certificate == null &&
                state.selected != null && when {
                    dock -> dockWeb && !state.extensionManager
                    wide -> !state.awaitingFirstFrame && !state.extensionManager
                    else -> !state.loading
                } && state.failure == null
            // Temporarily covering the page stops new drags. Opening the keyboard or
            // a menu must not replace the moving bar with a differently measured one.
            val collapsible = movableBar && !keepOpen && (actions.panel == null || actions.panel == TABS) &&
                !actions.menuOpen && !configure && !webIme
            val collapsed = remember(browser, kind, movableBar, state.selected, state.documentEpoch, dock) {
                mutableStateOf(false)
            }
            val gestureDriven = dock || wide
            val dockMotion = remember(collapsed, gestureDriven) {
                if (movableBar && gestureDriven) {
                    DockMotion(scope, if (dock) browser::confirmDocumentScroll else null)
                } else null
            }
            DisposableEffect(dockMotion) { onDispose { dockMotion?.dispose() } }
            LaunchedEffect(keepOpen, finding, dockMotion) {
                if (keepOpen || finding && wide) dockMotion?.expand()
            }
            val compact = dockMotion?.compact ?: collapsed.value
            val drawControls: @Composable () -> Unit = {
                if (!toolbarLoaded || finding) {
                    // The find editor takes over this row without moving the page or tab strip.
                    Spacer(Modifier.fillMaxWidth().height(if (wide) TabletNavigationHeight else NavigationRowHeight))
                }
                else if (homeCommands != null) {
                    HomeEditor(homeCommands, kind)
                } else NavigationBar(commands, actions, online, bar, fit, barAnchor, slotAnchor,
                    menuButton = menuAnchor?.button ?: Modifier, pinAnchors = pinAnchors, motion = dockMotion) { index ->
                    barPage = ToolbarDestination(bar, ToolbarSection.BUTTONS, index)
                }
            }
            val protectedBottom = with(density) { safeBottom.toDp() } + when {
                !dock || !showBars || webIme -> 0.dp
                else -> NavigationRowHeight
            }
            // The currently visible layer owns the material, including the
            // interval between submitting a search and Chromium's first frame.
            val pageBackdrop = !homeVisible && samplePage
            val modalSample = pageBackdrop && silverpoetry.rainium.design.needsOverlaySample()
            // All floating notices compete for one position. Keep the pending work
            // outside the slot so dismissing a dialog cannot replay a page action.
            var networkClosed by remember(state.selected, state.address, network) { mutableStateOf(false) }
            val canOverlay = !configure && !state.fullscreen && actions.panel == null &&
                !actions.menuOpen && !actions.showingPrompt() && state.webChoice == null &&
                state.repost == null && state.extensionPanel == null && certificate == null && state.failure == null
            val selectionVisible = canOverlay && state.webSelection != null && !state.home && !preparing
            val denied = actions.denial
            if (denied != null) LaunchedEffect(denied, commands.siteKey, state.documentEpoch) {
                if (denied.site == commands.siteKey && denied.document == state.documentEpoch) {
                    kotlinx.coroutines.delay(6000)
                }
                actions.finishDenial(denied, edit = false)
            }
            val desktopHelp = actions.desktopHelp
            if (desktopHelp != null) LaunchedEffect(desktopHelp) {
                kotlinx.coroutines.delay(7500)
                actions.finishDesktopHelp(desktopHelp)
            }
            val failedApp = actions.appFailure
            if (failedApp != null) LaunchedEffect(failedApp, canOverlay, editing, state.webSelection) {
                if (canOverlay && !editing && state.webSelection == null) {
                    kotlinx.coroutines.delay(if (failedApp.website == null) 3800L else 10_000L)
                }
                actions.finishAppFailure(failedApp, open = false)
            }
            val notice = when {
                !canOverlay || state.webSelection != null -> null
                state.copyProposal != null && !state.home -> BottomNotice.COPY
                network != null && !network.replacePage && !networkClosed && !state.loading && !network.problem.certificate &&
                    state.connection != Connection.DANGEROUS -> BottomNotice.NETWORK
                failedApp != null && !editing -> BottomNotice.APP_LINK
                imeVisible -> null
                denied != null && denied.site == commands.siteKey && denied.document == state.documentEpoch ->
                    BottomNotice.PERMISSION
                desktopHelp != null && (mode == BrowsingMode.REGULAR || desktopHelp.message != null) -> BottomNotice.DESKTOP_HELP
                mode == BrowsingMode.REGULAR && actions.pendingUndo != null -> BottomNotice.UNDO
                mode == BrowsingMode.REGULAR && actions.hasDownloadResult -> BottomNotice.DOWNLOAD
                online && !preparing && !webIme && network == null && state.storeNotice() ->
                    BottomNotice.EXTENSION
                state.startupIssue != null || state.sessionIssue != null -> BottomNotice.SESSION
                state.home && mode == BrowsingMode.REGULAR && !preparing && actions.updates.notice != null ->
                    BottomNotice.UPDATE
                state.home && mode == BrowsingMode.REGULAR && !preparing && actions.storeUpdates.notice ->
                    BottomNotice.STORE_UPDATES
                else -> null
            }
            // Only fixed chrome consumes Android layout space. A website inset
            // changes the renderer's usable height, never the outer view.
            val stableToolbar = !dock && bar.autoHide && showBars && certificate == null && editor == null &&
                (android.os.Build.VERSION.SDK_INT >= 30 || !webIme)
            val expandedProgress = remember { mutableFloatStateOf(0f) }
            val topMotion = if (wide && stableToolbar) {
                key(state.selected, state.documentEpoch, movableBar) {
                    rememberTabletCollapse(dockMotion?.progress ?: expandedProgress, showTabs)
                }
            } else null
            val statusInset = WindowInsets.statusBars.union(WindowInsets.displayCutout)
            val statusHeight = if (showBars) statusInset.getTop(density) else 0
            val railHeight = if (wide && showBars) with(density) {
                TabletNavigationHeight.roundToPx() + if (showTabs) TabletStripHeight.roundToPx() else 0
            } else 0
            // Lay out interactive HTML below the safe edge. Keep its rendering surface
            // anchored to y=0, including while the tablet rail is collapsing.
            val railInset = if (topMotion != null && !topMotion.atFullHeight) topMotion.small else railHeight
            val webTop = if (webWindow) statusHeight + railInset else 0
            val overlap = when {
                wide -> if (webWindow) 0 else if (topMotion != null) railInset else 0
                stableToolbar && !collapsed.value -> with(density) { NavigationRowHeight.roundToPx() }
                else -> 0
            }
            // API 30+ lays the stable Chromium surface behind the IME. Resize only
            // the document, once per keyboard target, never adding the covered dock.
            val keyboard by remember(ime, imeTarget, density, webIme, imeVisible) {
                derivedStateOf {
                    if (android.os.Build.VERSION.SDK_INT < 30 || !webIme || !imeVisible) 0
                    else imeTarget.getBottom(density).takeIf { it > 0 } ?: ime.getBottom(density)
                }
            }
            val webBottom = maxOf(overlap + nativeInset, keyboard)
            DisposableEffect(browser, state.selected, webTop, webBottom, underlay, pageSize) {
                if (pageSize == null) browser.setViewportInsets(webTop, webBottom, underlay)
                onDispose { }
            }
            // Only the active toolbar's narrow band feeds its glass. Popup and
            // notice captures share the same conflated channel.
            val topGlass = webWindow && groupedTop && !homeVisible
            val video = state.video
            val pill = remember(state.selected, video?.token) { VideoPillPosition() }
            val pillVisible = video != null && !state.home && !imeVisible && handoff == null && documentPlayer == null &&
                canOverlay && notice == null && !selectionVisible
            // A displaced control can leave the dock band. Reuse the popup
            // sample rather than stretching one row of pixels over the control.
            val awayFromDock by remember(pill) { derivedStateOf { pill.y < 1f } }
            val fullPill = pillVisible && (topGlass || wide || extendBottom || awayFromDock)
            val glass = rememberDockBackdrop(
                showBars && actions.options[Option.DOCK_BLUR] &&
                    !immersivePlayer && (!webIme || finding) && contentRendering.canDrawBackdrop(homeVisible) &&
                    (homeVisible || dock || groupedTop || modalSample || finding || selectionVisible || notice != null || pillVisible),
                browser, state, homeVisible, viewport, safeBottom, overlap + nativeInset - underlay, backdropUpdates = backdropUpdates,
                topInset = if (topGlass) statusHeight + railHeight else 0,
                overlayOnly = !topGlass && (wide || extendBottom) && notice == null,
                expanded = modalSample || fullPill || topGlass && notice != null || finding || selectionVisible || actions.menuOpen || actions.panel == ADDRESS || actions.panel == HOME_SEARCH ||
                    state.extensionPanel != null || state.copyProposal != null,
            )
            if (pageBackdrop) silverpoetry.rainium.design.BindPageBackdrop(glass?.popupSource)
            val recordBand = when (backdrop) {
                ToolbarBackdrop.TOP_RAIL -> true
                ToolbarBackdrop.FOOTER -> !webIme && samplePage
                else -> false
            }
            val bandGlass = if (recordBand && showBars && actions.options[Option.DOCK_BLUR] &&
                supportsGlass()) {
                if (backdrop == ToolbarBackdrop.FOOTER) rememberGlassSource { drawRect(footerTone) }
                else rememberGlassSource()
            } else null
            // The first page-band read belongs to the new document. Keep
            // the rail on the same material until the read has succeeded.
            val pendingGlass = if (topGlass && glass?.source == null &&
                actions.options[Option.DOCK_BLUR] && supportsGlass()) {
                val tone = launchTone ?: edge?.top ?: lastEdge ?: colors.surfaceContainerLow
                val sample = rememberGlassSource { drawRect(tone) }
                Spacer(Modifier.matchParentSize().glassSource(sample))
                sample
            } else null
            val toolbarGlass = when (backdrop) {
                ToolbarBackdrop.TOP_RAIL, ToolbarBackdrop.FOOTER -> bandGlass
                ToolbarBackdrop.CONTENT -> pendingGlass ?: glass?.source
                ToolbarBackdrop.NONE -> null
            }
            val clearHome = homeVisible && glass?.source != null && silverpoetry.rainium.design.LocalLiquidGlass.current
            val photo = if (clearHome && wallpaper != null) remember(wallpaper, style, viewport, rtl) {
                HomePhoto(wallpaper, style, viewport, rtl)
            } else null
            val artworkInk = when {
                !clearHome -> null
                blankStart -> colors.onSurface
                else -> style.solidInk ?: Color.White
            }
            val pageColor = if (!homeVisible && toolbarGlass != null && toolbarGlass == glass?.source) {
                val depth = if (groupedTop) railHeight else dockDepth
                pageInk(glass, androidx.compose.ui.unit.IntOffset(0, if (groupedTop) statusHeight else
                    viewport.height - safeBottom - depth), androidx.compose.ui.unit.IntSize(viewport.width, depth))
            } else null
            val railInk = if (clearHome && (groupedTop || dock) && homeCommands == null) {
                val centre = if (groupedTop) statusHeight + railHeight / 2 else viewport.height - safeBottom - dockDepth / 2
                remember(photo, centre, artworkInk) { photo?.inkAt(centre) ?: artworkInk }
            } else null
            val controls: @Composable () -> Unit = {
                CompositionLocalProvider(
                    LocalGlassSource provides toolbarGlass,
                    LocalWallpaperInk provides railInk,
                    LocalPageInk provides pageColor,
                    LocalContentColor provides (railInk ?: pageColor ?: LocalContentColor.current),
                ) { drawControls() }
            }
            if (homeVisible) {
                Box(Modifier.matchParentSize().glassSource(glass?.source)) {
                    if (blankStart) Spacer(Modifier.matchParentSize().background(colors.surface))
                    else HomeScene(editor, style, wallpaper, privateWallpaper)
                }
            }
            val scroll = remember(collapsed) { ToolbarScroll() }
            val drag = if (!collapsible) Modifier else if (dockMotion != null) {
                // Screen coordinates provide velocity. Only a change to the root
                // scroll offset can start collapsing a floating bottom toolbar.
                Modifier.then(ObserveDock(dockMotion))
            } else Modifier.motionEventSpy { event ->
                val y = event.rawY / density.density
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> scroll.begin(y)
                    MotionEvent.ACTION_MOVE -> scroll.move(y)
                    MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> scroll.end()
                }
            }
            // Share one root-offset subscription with the glass. No DOM probes
            // or additional bitmaps are needed to identify the scroll owner.
            val glassUpdates = if (pageBackdrop && !state.showProgress) glass?.updates else null
            // Nested scrollers, maps and JS-driven drags can repaint the page
            // without changing Chromium's root scroll offset. Observe the input
            // stream independently, including while auto-hide is disabled.
            // A conflated signal never consumes a gesture or moves the toolbar.
            val paintMotion = remember(glassUpdates) {
                if (glassUpdates == null) Modifier else Modifier.motionEventSpy { event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                            glassUpdates.trySend(Unit)
                    }
                }
            }
            val trackBar = !gestureDriven && collapsible
            val followRoot = dock && dockMotion != null && collapsible
            val observe = samplePage && (trackBar || followRoot || glassUpdates != null)
            val onOffset by rememberUpdatedState<(Float, Boolean) -> Unit> { offset, user ->
                glassUpdates?.trySend(Unit)
                if (followRoot) dockMotion.onRootOffset(offset, user)
                if (trackBar && !actions.menuOpen && actions.panel == null) {
                    collapsed.value = scroll.update(offset, user)
                }
            }
            DisposableEffect(browser, observe) {
                if (observe) {
                    browser.observeScroll { offset, user -> onOffset(offset, user) }
                }
                onDispose { if (observe) browser.observeScroll(null) }
            }
            if (enteringTab) {
                val paper = if (mode == BrowsingMode.PRIVATE) Color(0xFF142333) else colors.surfaceContainerLow
                val top = launchTone ?: paper
                Spacer(Modifier.matchParentSize().background(Brush.verticalGradient(
                    0f to top, .12f to top, .58f to paper)))
            }
            // Only the interactive column starts at the safe edge. The native
            // surface reaches through that edge without scaling the document.
            Column(Modifier.fillMaxSize()
                .then(if (!showBars) Modifier
                    else Modifier.windowInsetsPadding(insets.only(WindowInsetsSides.Horizontal))
                        .then(if (!wide) Modifier.windowInsetsPadding(
                            statusInset.only(WindowInsetsSides.Top))
                        else Modifier))
                // The system keyboard overlays the stable browser surface. Blink receives
                // the occluded region separately, including when the bottom bar is covered.
                .then(if (android.os.Build.VERSION.SDK_INT < 30 && showBars && !editing && !settling)
                    Modifier.imePadding() else Modifier)) {
                if (wide && showBars) {
                    // Paint the rail's overhanging shadow after the web surface. Its
                    // measured bounds still determine the same viewport and touch area.
                    Box(Modifier.fillMaxWidth().zIndex(1f)) {
                        if (homeCommands == null && !groupedTop) {
                            Spacer(Modifier.matchParentSize().background(if (mode == BrowsingMode.PRIVATE)
                                colors.surfaceContainerLowest else colors.surfaceContainer))
                        } else if (backdrop == ToolbarBackdrop.TOP_RAIL) {
                            // Record just the painted rail before its buttons and shadows. The
                            // web surface starts below it and the popup may sample a different area.
                            Spacer(Modifier.matchParentSize().glassSource(bandGlass).background(colors.surface))
                        } else if (topGlass && !enteringTab) {
                            // Include the gaps between floating controls. Paint
                            // through the real rail height, including tab rows
                            // and cutouts, without moving or intercepting HTML.
                            glass?.source?.let { source ->
                                silverpoetry.rainium.design.WebRailBackground(source, edge?.top ?: colors.surface,
                                    Modifier.matchParentSize().layout { measurable, constraints ->
                                        val h = constraints.maxHeight
                                        val w = constraints.maxWidth
                                        val strip = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(
                                            w, h + silverpoetry.rainium.design.WebRailOverhang.roundToPx()))
                                        layout(w, h) { strip.place(0, 0) }
                                    })
                            }
                            StatusLegibility(statusHeight, edge?.top, darkStatusIcons)
                        }
                        Column(Modifier.fillMaxWidth().windowInsetsPadding(statusInset.only(WindowInsetsSides.Top))) {
                            if (homeCommands != null) {
                                // Keep the canvas fixed as the top bar gives way to bottom edit controls.
                                Spacer(Modifier.height(if (showTabs) TabletNavigationHeight + TabletStripHeight else TabletNavigationHeight))
                            } else {
                                CompositionLocalProvider(
                                    LocalGlassSource provides toolbarGlass,
                                    LocalWallpaperInk provides railInk,
                                    LocalPageInk provides pageColor,
                                    LocalContentColor provides (railInk ?: pageColor ?: LocalContentColor.current),
                                ) {
                                    val topRows: @Composable () -> Unit = {
                                        Box(Modifier.fillMaxWidth()) { drawControls() }
                                        if (showTabs) {
                                            if (groupedTop && topMotion != null) {
                                                if (!compact) Box(Modifier.retreat(topMotion.progress, tabs = true)) {
                                                    TabletTabs(state, browser, actions, fit)
                                                }
                                            } else TabletTabs(state, browser, actions, fit)
                                        }
                                    }
                                    if (topMotion == null) topRows()
                                    else CollapsibleTabletBar(topMotion, groupedTop, compact, commands,
                                        expand = { dockMotion?.expand() }, content = topRows)
                                }
                            }
                        }
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { previews.viewport = it.boundsInRoot() }, contentAlignment = Alignment.Center) {
                    AndroidView(factory = { browser.view }, modifier = Modifier.fillMaxSize().then(paintMotion).then(drag)
                        // A SurfaceView punches through the window background.
                        // Keep its compositor running, but do not expose its old
                        // buffer through the home while waiting for the new frame.
                        .drawWithContent {
                            if (!homeVisible && !enteringTab) {
                                if (extendBottom) clipRect(bottom = (size.height - nativeInset).coerceAtLeast(0f)) {
                                    this@drawWithContent.drawContent()
                                } else drawContent()
                            }
                        }
                        .layout { measurable, constraints ->
                            val rail = topMotion?.heightPx() ?: railHeight
                            val origin = if (webWindow) statusHeight + rail else 0
                            val extra = if (webWindow) origin + overlap else topMotion?.heightPx() ?: overlap
                            val buffer = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(
                                pageSize?.width ?: constraints.maxWidth,
                                pageSize?.height ?: (constraints.maxHeight + extra)))
                            layout(constraints.maxWidth, constraints.maxHeight) { buffer.place(0, -origin) }
                        })
                    // Match a reserved viewport with one solid color. No copies of
                    // text, page buttons or stretched scanlines under the controls.
                    if (extendBottom && !homeVisible && !preparing && !state.home) {
                        // Paint outside the glass capture. Re-recording a backdrop
                        // must never clear the actual strip, even for one frame.
                        Spacer(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                            .height(with(density) { nativeInset.toDp() }).background(footerTone)
                            .glassSource(if (backdrop == ToolbarBackdrop.FOOTER) bandGlass else null))
                    }
                    if (network?.replacePage == true && !preparing && !state.home) {
                        Surface(Modifier.matchParentSize().padding(bottom = protectedBottom), color = colors.surface) {
                            Column(Modifier.fillMaxSize().browserVerticalScroll(rememberScrollState()).padding(28.dp),
                                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("连接未成功", style = MaterialTheme.typography.headlineSmall)
                                Spacer(Modifier.height(12.dp))
                                Text(network.problem.description, style = MaterialTheme.typography.bodyLarge,
                                    color = colors.onSurfaceVariant)
                                Spacer(Modifier.height(24.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    TextButton(onClick = { actions.run(BACK) }) { Text("返回") }
                                    BrowserButton(onClick = { actions.run(REFRESH) }, enabled = !state.loading) {
                                        Text(if (state.loading) "连接中…" else "重新加载")
                                    }
                                }
                            }
                        }
                    }
                    // Cover Chromium's entire surface until the destination presents a frame.
                    // Only interactive controls avoid the dock and the system gesture inset.
                    if (preparing && fromHome) Surface(Modifier.matchParentSize(), color = colors.surface) {
                        if (online && !blankStart) {
                            val width = frame.width
                            val height = frame.height
                            Box(Modifier.fillMaxSize().clipToBounds()
                                .layout { measurable, constraints ->
                                    val backdrop = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(
                                        width.roundToPx(), height.roundToPx()))
                                    layout(constraints.maxWidth, constraints.maxHeight) {
                                        val viewport = previews.viewport
                                        backdrop.place(-viewport.left.toInt(), -viewport.top.toInt())
                                    }
                                }) {
                                HomeBackdrop(style, wallpaper, privateWallpaper)
                            }
                        }
                    }
                    // A dock crop contains the theme fallback outside its narrow band.
                    // Never show it behind an arbitrary selection on the page.
                    ViewportControls(Modifier.matchParentSize().padding(bottom = protectedBottom),
                        if (selectionVisible) glass?.popupSource else glass?.source) {
                        if (selectionVisible) {
                            state.webSelection?.let { selection ->
                                SelectionBar(selection, commands.enabled(SHARE), actions::editSharedText,
                                    open = { url ->
                                        if (browser.policy.accepts(url)) {
                                            browser.open(mode, start = false)
                                            browser.navigate(url)
                                        }
                                    },
                                    share = actions::shareLink)
                            }
                        }
                        val placement = Modifier.align(Alignment.BottomCenter).zIndex(1f)
                        val message = placement.padding(12.dp).widthIn(max = 440.dp)
                        when (notice) {
                            BottomNotice.COPY -> state.copyProposal?.let { request ->
                                BrowserMessage(message,
                                    action = { MessageAction("复制", { request.finish(true) }) },
                                    dismissAction = { MessageClose("取消复制") { request.finish(false) } },
                                ) {
                                    Column {
                                        Text("网页请求复制文字", style = MaterialTheme.typography.labelLarge)
                                        Text(request.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                            BottomNotice.DESKTOP_HELP -> desktopHelp?.let { event -> key(event) {
                                silverpoetry.rainium.design.MiuixActionMessage(
                                    event.message ?: if (event.settings) "未添加到桌面，请检查快捷方式权限" else "暂时无法添加到桌面",
                                    null, if (event.settings) "设置" else null, if (event.settings) 6200 else 2100, placement,
                                    onAction = {
                                        actions.finishDesktopHelp(event)
                                        if (event.settings) openShortcutSettings(context)
                                    },
                                    onDismiss = { actions.finishDesktopHelp(event) },
                                )
                            } }
                            BottomNotice.APP_LINK -> failedApp?.let { event -> key(event) {
                                val position = if (webIme) placement.imePadding() else placement
                                silverpoetry.rainium.design.MiuixActionMessage(
                                    "没有找到可打开此链接的应用", event.website,
                                    event.website?.let { "浏览网页" }, if (event.website == null) 2400L else 6500L,
                                    position,
                                    onAction = { actions.finishAppFailure(event, open = true) },
                                    onDismiss = { actions.finishAppFailure(event, open = false) },
                                )
                            } }
                            BottomNotice.PERMISSION -> denied?.let { event -> key(event) {
                                silverpoetry.rainium.design.MiuixActionMessage(
                                    if (event.feature == SiteFeature.LOOPBACK_NETWORK) "已阻止网站访问本机服务"
                                    else "已拒绝" + event.feature.label + "请求",
                                    null, "设置", 4200, placement,
                                    onAction = { actions.finishDenial(event, edit = true) },
                                    onDismiss = { actions.finishDenial(event, edit = false) },
                                    leading = { Icon(event.feature.symbol, null, Modifier.size(19.dp)) })
                            } }
                            BottomNotice.UNDO -> TabUndo(actions, message)
                            BottomNotice.DOWNLOAD -> DownloadReady(actions, placement)
                            BottomNotice.NETWORK -> network?.let { failure ->
                                BrowserMessage(message, action = {
                                    MessageAction(if (failure.retryable) "重试" else "返回",
                                        { actions.run(if (failure.retryable) REFRESH else BACK) })
                                }, dismissAction = { MessageClose { networkClosed = true } }) {
                                    Text(failure.problem.description)
                                }
                            }
                            BottomNotice.EXTENSION -> EdgeDownload(browser, state, actions.storeUpdates.catalog,
                                Modifier.align(Alignment.BottomCenter).zIndex(1f).padding(12.dp)) {
                                actions.showExtensionSettings = true
                            }
                            BottomNotice.UPDATE -> actions.updates.notice?.let { tag ->
                                BrowserMessage(message,
                                    action = { MessageAction("查看", { actions.releasePage(tag) }) },
                                    dismissAction = { MessageClose { actions.updates.dismiss(tag) } },
                                ) { Text("发现 Rainium 新版本 $tag") }
                            }
                            BottomNotice.STORE_UPDATES -> BrowserMessage(message,
                                action = { MessageAction("查看", {
                                    actions.showUpdates = true
                                    preferencesOpen = true
                                    actions.storeUpdates.dismiss()
                                }) },
                                dismissAction = { MessageClose { actions.storeUpdates.dismiss() } },
                            ) { Text("有 ${actions.storeUpdates.available.size} 个扩展可以更新") }
                            BottomNotice.SESSION, null -> Unit
                        }
                        BrowserNotice(state, display = notice == BottomNotice.SESSION, modifier = message)
                        if (state.capture.active && !configure && !state.home && !actions.menuOpen &&
                            actions.panel == null && state.extensionPanel == null) {
                            val currentSite = SiteKey.from(state.selected, state.address, browser.policy)
                            if (currentSite != null) ActiveCapture(state.capture,
                                Modifier.align(Alignment.TopCenter).zIndex(2f).statusBarsPadding().padding(8.dp)) {
                                browser.siteAction(currentSite, SiteAction.StopCapture) { result ->
                                    if (result != SiteActionResult.FINISHED) actions.run(SITE)
                                }
                            }
                        }
                        if (certificate != null && !state.home && state.failure == null) {
                            CertificatePage(certificate, browser.view, { browser.certificateSource(certificate) }) {
                                browser.respondToCertificate(certificate, it)
                            }
                        }
                        if (state.failure != null) InterruptedPage(state, actions)
                        if (state.fullscreen && !playerCoversPage) {
                            val host = state.selected?.let { state.origins[it.id]?.label }.orEmpty()
                            FullscreenNotice(host, Modifier.align(Alignment.TopCenter)) { actions.run(BACK) }
                        }
                        // Keep the existing composition only when the same tab leaves its home.
                        // Restored pages and external links must not flash an unrelated home.
                        if (!blankStart && (state.home || (online && preparing && fromHome))) {
                            if (homeContentReady) {
                                val interactive = state.home && opening == null
                                // Freeze input, not geometry. Removing the edit affordances or
                                // the empty site row would reflow the home before first paint.
                                Box(if (interactive) arrival else Modifier.blockMovingTouches(true).clearAndSetSemantics {}) {
                                    // Only saved shortcut tiles may resolve their local pictures in a private tab.
                                    val siteIcons = browser.icons.takeIf { !privateWallpaper || commands.privateVisibility.sites }
                                    CompositionLocalProvider(
                                        LocalSiteIcons provides siteIcons,
                                        LocalWallpaperInk provides artworkInk.takeIf { editor == null },
                                        LocalHomePhoto provides photo.takeIf { editor == null },
                                    ) {
                                        LocalHome(privateWallpaper, commands.privateVisibility.sites, { if (interactive) actions.run(HOME_SEARCH) },
                                            displayed ?: HomeLayout(),
                                            // Keep the captured minute for a long pull, resume the live
                                            // clock when leaving the grid, before the page expands.
                                            contentRendering.active && (overview == null || overview.returningState.value),
                                            actions.options[Option.HOME_EDIT], actions.options[Option.HOME_EDIT_LEFT],
                                            if (layout != null || readFailed) ({
                                                val saved = layout
                                                when {
                                                    !interactive || homeEdit != null -> null
                                                    saved == null -> { editError = true; null }
                                                    else -> HomeEditSession(saved).also { homeEdit = it }
                                                }
                                            }) else null,
                                            { if (interactive) navigate(it) }, picture, state.restorableTabs, editing,
                                            { homeSlot = it }, kind, homeCommands, homePins,
                                            if (online && interactive && editor == null && !editing) {
                                                { scanning = true }
                                            } else null,
                                            { from, to ->
                                                val saved = layout
                                                if (interactive && editor == null && saved != null && mode == BrowsingMode.REGULAR) {
                                                    homeEdit = HomeEditSession(saved).apply { editTile(from, to) }
                                                }
                                            },
                                            dismissResume = { if (interactive) browser.dismissSessionRestore() }) {
                                                if (interactive) browser.restoreSession()
                                            }
                                    }
                                    if (!interactive) Spacer(Modifier.matchParentSize().pointerInput(Unit) {
                                        awaitPointerEventScope {
                                            while (true) awaitPointerEvent().changes.forEach { it.consume() }
                                        }
                                    })
                                }
                            }
                        }
                        if (showBars && !state.fullscreen && !dock && !groupedTop && (wide || !collapsed.value)) {
                            PageProgress(opening != null || state.showProgress,
                                Modifier.align(if (wide) Alignment.TopCenter else Alignment.BottomCenter))
                        }
                        if (state.selected == null) {
                            BrowserButton(onClick = { actions.run(TABS) }) { Text("打开标签页") }
                        }
                    }
                    if (video != null && pillVisible) {
                        val clearance = when {
                            !dock -> 0.dp
                            compact -> CompactBarHeight
                            else -> NavigationRowHeight
                        }
                        CompositionLocalProvider(LocalGlassSource provides if (fullPill) glass?.popupSource ?: glass?.source else glass?.source) {
                            VideoPill(video, actions.options.tools.inline, glass, pill,
                                with(density) { safeBottom.toDp() } + clearance,
                                chooseVideo = { actions.run(VIDEOS) },
                                launchPlayer = {
                                    triedVideo = true
                                    playVideo(video)
                                }) { browser.controlVideo(video, it) }
                        }
                    }
                }
                if ((dock || wide) && showBars) {
                    if (!gestureWeb) Spacer(Modifier.fillMaxWidth().navigationBarsPadding())
                } else if (!wide && showBars && (android.os.Build.VERSION.SDK_INT >= 30 || !webIme) &&
                    (!collapsed.value || stableToolbar || mode == BrowsingMode.PRIVATE)) {
                    Column(Modifier.fillMaxWidth()
                        .background(if (transparentTools) androidx.compose.ui.graphics.Color.Transparent
                            else if (mode == BrowsingMode.PRIVATE) PrivateBarSurface
                            else if (collapsed.value) edge?.bottom ?: colors.surface
                            else if (state.home) colors.surface.copy(alpha = .82f)
                            else edge?.bottom?.let { androidx.compose.ui.graphics.lerp(colors.surface, it, .12f) } ?: colors.surface)
                        .navigationBarsPadding()) {
                        if (!collapsed.value) controls()
                    }
                }
            }
            if (dock && showBars && !webIme) {
                Box(Modifier.align(Alignment.BottomCenter).windowInsetsPadding(
                    dockInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
                    controls()
                }
            }
            if (!wide && webWindow && !homeVisible && !enteringTab) {
                StatusLegibility(statusHeight, edge?.top, darkStatusIcons)
            }
            CompositionLocalProvider(LocalGlassSource provides glass?.popupSource) {
                if (finding) {
                    if (!commands.enabled(FIND)) LaunchedEffect(Unit) { actions.dismiss() }
                    else key(state.selected, state.address) {
                        CompositionLocalProvider(LocalGlassSource provides
                            (if (wide) toolbarGlass ?: glass?.popupSource else glass?.popupSource)) {
                            FindOnPage(browser, wide, actions::dismiss)
                        }
                    }
                } else PreparedMenu(commands, actions, bar, choices,
                    // Find replaces the whole toolbar. Its detached button cannot be an exit target.
                    anchor = actions.menu.entry.shortcutId?.let(pinAnchors::get) ?: menuAnchor,
                    ready = !online || homeStore == null || layout != null || readFailed,
                    settings = if (online) ({
                        actions.dismiss()
                        preferencesOpen = true
                    }) else null,
                    edit = if (bars[kind] == null) null else ({ section ->
                        actions.dismiss()
                        barPage = ToolbarDestination(bar, section)
                    }))
            }

            TabUndoLifetime(actions, mode)
            if (editor != null && homeStore != null) HomeEditorOverlay(editor, kind, homeStore)
            if (editing) key(state.selected, actions.panel, actions.sharedText) {
                CompositionLocalProvider(LocalGlassSource provides glass?.popupSource) {
                    val source = if (homeInput) InputSource.HOME else InputSource.ADDRESS_BAR
                    val homeAnchor = if (homeInput) homeSlot?.translate(-paneOrigin) else null
                    AddressPanel(state, catalog, browser, source, actions.bookmarks, actions.options,
                        if (homeInput) homeAnchor?.top else if (wide) barY - paneOrigin.y else null, actions.sharedText,
                        wide, if (homeInput) homeAnchor.takeIf { window.floating || groupedTop } else addressSlot,
                        navigate, actions::dismiss,
                        floating = window.floating || groupedTop, focusWidthDp = fit.tabletBar?.editingWidth,
                        toolbarGlass = if (homeInput) glass?.source else toolbarGlass,
                        fieldInk = if (homeInput) {
                            homeAnchor?.let { photo?.inkAt(it.center.y.toInt(), it.left, it.width) } ?: artworkInk
                        } else railInk ?: pageColor, settingsOpen = engineSettings,
                        paneOriginX = paneOrigin.x, openSettings = if (searchModel != null) ({ engineSettings = true }) else null)
                }
            }
            state.extensionPanel?.let { panel ->
                key(panel.instance) {
                    browser.extensionView(panel)?.let { ExtensionOverlay(panel, it, window.expanded && wide, actions) { browser.back() } }
                }
            }

            documentPlayer?.let { active ->
                key(active) {
                    DocumentPlayerOverlay(active, actions.options, state.title,
                        state.selected?.mode == BrowsingMode.REGULAR, playerWindow,
                        remember { IconOrigin.from(state.address, browser.policy)?.label }) {
                        if (documentPlayer === active) documentPlayer = null
                    }
                }
            }
            handoff?.let { active ->
                val controls = media.takeIf { publishMedia != null && state.selected?.mode == BrowsingMode.REGULAR }
                key(active) {
                    val origin = remember { IconOrigin.from(state.address, browser.policy)?.label }
                    val pageTitle = remember { state.title }
                    PlayerOverlay(active, playerWindow, controls, actions.options, pageTitle, origin,
                        smallPlayer, { smallPlayer = it }, usePageDecoder = {
                            val target = state.video
                            val presentation = if (target != null && handoff === active)
                                browser.documentPlayer(target) else null
                            if (presentation != null) {
                                smallPlayer = false
                                handoff = null
                                documentPlayer = presentation
                            }
                            presentation != null
                        }) { smallPlayer = false; handoff = null }
                }
            }
        }
    }
    state.repost?.let { request -> key(request) { EnginePrompt(request) {} } }
    if (state.repost == null && state.webChoice == null) DownloadPrompts(actions, mode)
    state.webChoice?.let { request -> key(request) { WebChoiceDialog(request) } }
    if (settingsMotion != null) PageSlide(settingsMotion, preferencesOpen) {
        val showSettings = preferencesOpen && !guideOpen && !editingBar && !searchSettingsOpen
        Box(Modifier.renderContent(settingsRendering).then(if (showSettings) Modifier else
            Modifier.clearAndSetSemantics {}.focusProperties { canFocus = false })) {
            SettingsScreen(actions, catalog, bars, window, frame, toolbarStore != null, writingBar, barError, ::savePreference,
                edit = { bar, section ->
                    barPage = ToolbarDestination(bar, section)
                }, close = { preferencesOpen = false }, guide = { guideOpen = true }, searchModel = searchModel, active = showSettings)
        }
    }
    if (guideMotion != null && regular) PageSlide(guideMotion, guideOpen) {
        Box(Modifier.renderContent(guideRendering)) {
            SetupGuide(actions, window.kind, layout, homeStore, { layout = it },
                searchModel,
                if (searchModel != null) ({ engineSettings = true }) else null,
                active = guideOpen && !searchSettingsOpen, close = { guideOpen = false },
                openStore = { url ->
                    if (actions.visitExtension(url)) {
                        guideOpen = false
                        preferencesOpen = false
                    }
                })
        }
    }
    if (searchModel != null && searchMotion != null) PageSlide(searchMotion, searchSettingsOpen) {
        SearchSettings(searchModel, back = {
            if (engineSettings) engineSettings = false else actions.dismiss()
        }, active = searchSettingsOpen, manageOnly = preferencesOpen && !guideOpen && !engineSettings)
    }
    if (toolbarStore != null && toolbarMotion != null) PageSlide(toolbarMotion, editingBar) {
        val page = barPage ?: return@PageSlide
        key(page) {
            ToolbarEditor(page.initial, toolbarStore, page.section, choices, actions, page.gap,
                window, toolbarWidth, online, {
                if (barPage === page) bars.putAll(it.placements())
                page.visible = false
            }, { page.visible = false })
        }
    }
    if (editError && homeStore != null && state.home && mode == BrowsingMode.REGULAR) {
        if (readFailed) BrowserDialog(onDismissRequest = { editError = false },
            title = { Text("无法读取主页设置") }, text = { Text("原有设置已保留，请重新打开浏览器后再试。") },
            confirmButton = { Action({ editError = false }, closeOnClick = true) { Text("知道了") } })
    }
    if (document != null) {
        OpenLocalDocument(mode == BrowsingMode.PRIVATE, actions::dismiss, document)
    }
    if (downloadsMotion != null) PageSlide(downloadsMotion, inDownloads) {
        DownloadsPage(browser, state.selected, mode, state.address.takeIf { commands.enabled(SHARE) },
            actions.downloadAddress, actions::takeDownloadAddress, actions::dismiss, rendering)
    }
    if (libraryMotion != null) LibraryNavigation(actions, state, browser, commands, homePins,
        libraryMotion, inLibrary, canShowLibrary)
    when (actions.panel) {
        DIAGNOSTICS -> AboutRainium(actions.chromiumVersion, actions::dismiss)
        TABS -> if (overview != null) TabOverview(browser, state, actions, previews, playerWindow, window.tablet, overview)
        PIN_DESKTOP -> {
            val target = actions.shareTarget
            val site = commands.siteKey
            if (site != null && target != null && commands.enabled(PIN_DESKTOP) &&
                target.first == state.selected && target.second == state.address) {
                DesktopPanel(actions::dismiss) { install ->
                    if (actions.panel == PIN_DESKTOP) {
                        actions.dismiss()
                        if (!browser.addToDesktop(site, install)) actions.showDesktopHelp(false)
                    }
                }
            } else LaunchedEffect(Unit) { actions.dismiss() }
        }
        PIN_HOME -> LaunchedEffect(state.selected, state.address) {
            if (commands.enabled(PIN_HOME)) homePins?.add(state.title, state.address)
            actions.dismiss()
        }
        VIDEOS, TEXT_SIZE -> {
            val tool = checkNotNull(actions.panel)
            if (!commands.enabled(tool)) LaunchedEffect(Unit) { actions.dismiss() }
            else key(state.selected, state.address, tool) {
                PageTools(tool, browser, { selected ->
                    actions.dismiss()
                    if (selected.externalOrigin == null) {
                        triedVideo = true
                        requestedVideo = selected
                    }
                }, actions::dismiss)
            }
        }
        ADDRESS -> if (!online) AddressDialog(state, catalog, browser, InputSource.ADDRESS_BAR, actions, actions::dismiss)
        SHARE, SHARE_QR -> {
            val target = actions.shareTarget
            if (target != null && commands.enabled(SHARE) && target.first == state.selected && target.second == state.address) {
                LaunchShare(actions.sharedLink ?: target.second,
                    if (actions.sharedLink == null) state.title else "", actions.panel == SHARE_QR, actions)
            } else LaunchedEffect(Unit) { actions.dismiss() }
        }
        SITE -> {
            val initial = actions.site
            if (initial != null && initial.key == commands.siteKey) SitePanel(initial, browser, actions::dismiss, actions.siteFocus,
                state.address, commands, actions::run)
            else LaunchedEffect(Unit) { actions.dismiss() }
        }
        SAVE_BOOKMARK -> {
            val store = actions.bookmarks
            val page = Bookmark.fromPage(state)
            if (store != null && page != null && commands.enabled(BOOKMARKS)) {
                key(page.url) { SavePage(store, page, actions::dismiss) }
            } else LaunchedEffect(Unit) { actions.dismiss() }
        }
        else -> Unit
    }
    if (actions.gestures.hint != null) Box(Modifier.fillMaxSize()) {
        SwipeHint(actions.gestures, window.tablet)
    }
    if (scanMotion != null) PageSlide(scanMotion, scannerVisible) {
        Box(Modifier.fillMaxSize()
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }) {
            silverpoetry.rainium.scanner.QrScanner(scannerVisible, { url ->
                if (state.home && browser.policy.accepts(url) && navigate(url)) scanning = false
            }, { scanning = false })
        }
    }
}

@Composable
private fun LibraryNavigation(actions: BrowserActions, state: WindowState, browser: BrowserViewport,
    commands: CommandContext, homePins: HomePins?, motion: PageMotion, requested: Boolean, allowed: Boolean) {
    val panel = actions.panel
    var previous by remember { mutableStateOf(BOOKMARKS) }
    if (requested) SideEffect { previous = checkNotNull(panel) }
    if (requested && !allowed) {
        LaunchedEffect(panel) { actions.dismiss() }
        return
    }
    val selected = if (requested) panel else previous
    if (actions.library.owner != state.selected || selected == null || !commands.enabled(selected)) return
    PageSlide(motion, requested) {
        CompositionLocalProvider(LocalSiteIcons provides browser.icons) {
            key(actions.library) {
                LibraryPager(actions, selected == HISTORY, commands.enabled(BOOKMARKS) && commands.enabled(HISTORY)) { history, ui ->
                    if (history) browser.historyStore?.let { store ->
                        HistoryPanel(actions, ui, store, { actions.openFromCollection(HISTORY, it.url) },
                            actions::dismiss, homePins)
                    } else actions.bookmarks?.let { store ->
                        val page = remember(state.address, state.title, state.selected, state.home, state.loading, state.failure) {
                            Bookmark.fromPage(state)
                        }
                        BookmarkPanel(actions, ui, store, page,
                            { actions.openFromCollection(BOOKMARKS, it.url) }, actions::dismiss, homePins) { list ->
                            val ctx = actions.context()
                            ctx.enabled(BOOKMARKS) && ctx.state.selected == actions.library.owner &&
                                list.all { item -> browser.open(ctx.mode, start = false); browser.navigate(item.url) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InterruptedPage(state: WindowState, actions: BrowserActions) {
    val retry = state.failure == PageFailure.RELOADABLE
    Surface(Modifier.fillMaxSize().clickable(enabled = false) {}) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = 400.dp).browserVerticalScroll(rememberScrollState()).padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(if (state.failedInitialAddress != null) "未能打开网页" else "网页已停止运行", style = MaterialTheme.typography.headlineSmall)
                Text(if (state.failedInitialAddress != null) "可重新加载，或点地址栏修改网址。"
                    else if (retry) "重新加载可再试一次，未保存的内容可能已丢失。"
                    else "为避免重复提交，请返回后重新打开网页。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (retry) BrowserButton(onClick = { actions.run(REFRESH) }, enabled = !state.loading) {
                        Text(if (state.loading) "正在加载" else "重新加载")
                    } else if (state.canBack) BrowserButton(onClick = { actions.run(BACK) }) { Text("返回") }
                    TextButton(onClick = { actions.run(CLOSE_TAB) }) { Text("关闭标签页") }
                }
            }
        }
    }
}

@Composable
private fun ViewportControls(
    modifier: Modifier, source: silverpoetry.rainium.design.GlassSource?, content: @Composable BoxScope.() -> Unit,
) {
    CompositionLocalProvider(LocalGlassSource provides source) {
        Box(modifier, contentAlignment = Alignment.Center, content = content)
    }
}

@Composable
private fun BrowserNotice(state: WindowState, display: Boolean, modifier: Modifier) {
    val startup = state.startupIssue
    val issue = state.sessionIssue
    val message = when {
        startup != null -> startup.label + "失败。请重新打开网页，书签和标签已保留。"
        issue == SessionIssue.DAMAGED -> "上次的标签页无法恢复。原文件已保留。"
        issue == SessionIssue.UNAVAILABLE -> "暂时无法读取标签页。为保护原记录，本次不会覆盖。"
        issue == SessionIssue.SAVE_FAILED -> "标签页保存失败。请检查设备剩余空间。"
        issue == SessionIssue.PAGE_REJECTED -> "这个标签页无法恢复，已回到主页。"
        else -> return
    }
    var dismissed by remember(message) { mutableStateOf(false) }
    if (dismissed || !display || (startup == null && state.selected?.mode != BrowsingMode.REGULAR)) return
    if (startup == null) {
        val duration = androidx.compose.ui.platform.LocalAccessibilityManager.current
            ?.calculateRecommendedTimeoutMillis(6000L, containsText = true, containsControls = true) ?: 6000L
        LaunchedEffect(message) {
            kotlinx.coroutines.delay(duration)
            dismissed = true
        }
    }
    BrowserMessage(
        modifier = modifier,
        dismissAction = { MessageClose { dismissed = true } }
    ) { Text(message) }
}

@Composable
private fun FullscreenNotice(host: String, modifier: Modifier, exit: () -> Unit) {
    var visible by remember(host) { mutableStateOf(true) }
    LaunchedEffect(host) {
        kotlinx.coroutines.delay(3600)
        visible = false
    }
    if (visible) Surface(onClick = exit, modifier = modifier.safeDrawingPadding().padding(16.dp)
        .widthIn(max = 480.dp), shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.inverseSurface, contentColor = MaterialTheme.colorScheme.inverseOnSurface) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (host.isNotBlank()) Text(host, Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            Text("返回退出全屏", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddressDialog(state: WindowState, catalog: SearchCatalog?, browser: BrowserViewport, source: InputSource,
    actions: BrowserActions, dismiss: () -> Unit) {
    var text by remember { mutableStateOf(TextFieldValue(state.address, TextRange(0, state.address.length))) }
    var message by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val submit = {
        val target = catalog?.let { SearchResolver.resolve(text.text, source, it) }
        message = when (target) {
            null -> "搜索设置不可用"
            is Destination.Error -> "请检查输入的网址或关键词"
            is Destination.Query -> if (browser.navigate(target.url)) {
                dismiss()
                ""
            } else "请使用 HTTPS 搜索地址"
            is Destination.Web -> if (browser.navigate(target.url)) {
                dismiss()
                ""
            } else "无法打开，请检查网址和端口"
        }
    }
    BrowserDialog(onDismissRequest = dismiss, title = { Text(if (source == InputSource.HOME) "主页搜索" else "地址栏") },
        bodyScrolls = true, text = {
            Column(Modifier.browserVerticalScroll(rememberScrollState())) {
                BrowserField(text, { text = it; message = "" },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go, autoCorrectEnabled = false),
                    keyboardActions = KeyboardActions(onGo = { submit() }), label = "输入关键词或网址")
                Text(message.ifEmpty {
                    if (browser.policy == NavigationPolicy.OFFLINE) "仅可浏览内置页面" else "仅限本机测试地址"
                }, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium)
            }
            LaunchedEffect(Unit) { focus.requestFocus() }
        },
        dismissButton = { if (!state.home) Action(onClick = { actions.run(if (state.loading) STOP else REFRESH) }) { Text(if (state.loading) "停止" else "刷新")
        } },
        confirmButton = {
            if (browser.policy == NavigationPolicy.OFFLINE) Action(onClick = dismiss) { Text("关闭") }
            else Action(onClick = submit, enabled = text.text.isNotBlank()) { Text("前往") }
        })
}

/** Prepare once after the first window frame, without subscribing the web viewport to menu taps. */
@Composable
private fun PreparedMenu(
    commands: CommandContext, actions: BrowserActions, bar: Toolbar, choices: List<ExtensionShortcut>,
    anchor: ToolbarPopupAnchor?, ready: Boolean, settings: (() -> Unit)?, edit: ((ToolbarSection) -> Unit)?,
) {
    var prepared by remember(actions) { mutableStateOf(false) }
    LaunchedEffect(actions, ready, anchor) {
        if (ready && anchor == null) {
            withFrameNanos { }
            withFrameNanos { }
            prepared = true
        }
    }
    // The transform needs an idle state before the press. Its grid is only composed while active.
    if (anchor != null || prepared || actions.menuOpen) BrowserMenu(commands, actions, bar, choices, settings, edit, anchor)
}


/** Keep the document visible behind status icons, including over a gradient. */
@Composable
private fun StatusLegibility(heightPx: Int, tone: Color?, darkIcons: Boolean) {
    // The compositor already paints this area. Until the document confirms
    // an edge, leave it untouched instead of tinting a dark header white.
    if (heightPx <= 0 || tone == null) return
    StatusLegibility(with(LocalDensity.current) { heightPx.toDp() },
        tone, if (darkIcons) .44f else .54f)
}

@Composable
internal fun StatusLegibility(height: androidx.compose.ui.unit.Dp, tint: Color, strength: Float = .80f) {
    if (height <= 0.dp) return
    // Keep contrast over the icons and feather both ends smoothly. Status-only
    // mode uses the compositor colour, never a second readback of the page.
    val extent = height + 27.dp
    val brush = remember(tint, height, strength) {
        Brush.verticalGradient(
            0f to tint.copy(alpha = strength),
            height * .48f / extent to tint.copy(alpha = strength * .96f),
            height * .74f / extent to tint.copy(alpha = strength * .82f),
            height / extent to tint.copy(alpha = strength * .55f),
            (height + 9.dp) / extent to tint.copy(alpha = strength * .27f),
            (height + 18.dp) / extent to tint.copy(alpha = strength * .08f),
            1f to tint.copy(alpha = 0f),
        )
    }
    Spacer(Modifier.fillMaxWidth().height(extent).background(brush))
}
