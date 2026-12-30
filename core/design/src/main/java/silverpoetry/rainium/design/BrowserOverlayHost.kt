package silverpoetry.rainium.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.Backdrop

private class OverlayLayers(val source: GlassSource?) {
    var readers by mutableIntStateOf(0)
    var modals by mutableIntStateOf(0)
    var page by mutableStateOf<PageLayer?>(null)
}

// A null layer on an active native page means the compositor is not ready yet.
// It must not be confused with a Compose-only screen that can be recorded directly.
internal class PageLayer(val source: GlassSource?)

private val LocalLayers = staticCompositionLocalOf<OverlayLayers?> { null }

/** One MIUIX overlay stack per window. Record only the underlying page, only while a
 * consumer is mounted. A dialog never samples itself or captures another window. */
@Composable
internal fun BrowserOverlayHost(blur: Boolean, content: @Composable () -> Unit) {
    val source = if (blur && supportsGlass()) rememberGlassSource() else null
    val layers = remember(source) { OverlayLayers(source) }
    CompositionLocalProvider(LocalLayers provides layers) {
        Scaffold(containerColor = Color.Transparent, contentWindowInsets = WindowInsets(0)) {
            Box(Modifier.fillMaxSize().glassSource(if (layers.page == null && layers.readers > 0) source else null)
                .then(if (layers.modals > 0) Modifier.clearAndSetSemantics {}.focusProperties { canFocus = false }
                    else Modifier)) {
                content()
            }
        }
    }
}

/** A dropdown inside a sheet or dialog sees its immediate parent. MIUIX
 * renders popups outside this subtree. Record the panel only while a nested
 * consumer is active, without starting another scaffold or sampling the page. */
@Composable
internal fun PanelBackdrop(content: @Composable () -> Unit) {
    val source = if (LocalLayers.current?.source != null && supportsGlass()) rememberGlassSource() else null
    val layers = remember(source) { OverlayLayers(source) }
    CompositionLocalProvider(LocalLayers provides layers) {
        Box(Modifier.glassSource(if (layers.readers > 0) source else null)
            .then(if (layers.modals > 0) Modifier.clearAndSetSemantics {}.focusProperties { canFocus = false }
                else Modifier)) {
            content()
        }
    }
}

@Composable
internal fun overlayBackdrop(modal: Boolean = true, active: Boolean = true, sample: Boolean = true): Backdrop? {
    val layers = LocalLayers.current ?: return null
    if (active) DisposableEffect(layers, modal, sample) {
        if (sample) layers.readers++
        if (modal) layers.modals++
        onDispose {
            if (sample) layers.readers--
            if (modal) layers.modals--
        }
    }
    if (!sample) return null
    val page = layers.page
    return if (page == null) layers.source?.layer else page.source?.layer
}

@Composable
internal fun feedbackGlassEnabled(): Boolean = LocalLayers.current?.source != null

@Composable
fun needsOverlaySample(): Boolean {
    val layers = LocalLayers.current ?: return false
    return layers.source != null && layers.readers > 0
}

/** Use the same full, pre-chrome sample as the browser menu. A SurfaceView
 * punches a hole in the Compose recording, so a partially recorded background
 * would show the edge of the toolbar through the middle of a dialog. */
@Composable
fun BindPageBackdrop(source: GlassSource?) {
    val layers = LocalLayers.current ?: return
    if (layers.source == null) return
    DisposableEffect(layers, source) {
        val page = PageLayer(source)
        layers.page = page
        onDispose { if (layers.page === page) layers.page = null }
    }
}

/** MIUIX disables its back callback as soon as show becomes false. Keep the
 * departing surface in charge of Back until its actual transition completes. */
@Composable
internal fun GuardOverlayExit(closing: Boolean) {
    if (closing) OverlayBackHandler {}
}

@Composable
internal fun OverlayBackHandler(onBack: () -> Unit) {
    if (androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner.current != null) {
        val state = androidx.navigationevent.compose.rememberNavigationEventState(
            currentInfo = androidx.navigationevent.NavigationEventInfo.None)
        androidx.navigationevent.compose.NavigationBackHandler(state = state, onBackCompleted = onBack)
    } else if (androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current != null) {
        androidx.activity.compose.BackHandler(onBack = onBack)
    }
}

/** Context menus normally own their own Compose recording. Over an Android
 * surface they must instead use the renderer's sample, just like dialogs. */
@Composable
internal fun contextMenuPage(active: Boolean): PageLayer? {
    val layers = LocalLayers.current ?: return null
    if (!active || layers.page == null) return null
    DisposableEffect(layers) {
        layers.readers++
        onDispose { layers.readers-- }
    }
    return layers.page
}
