package silverpoetry.rainium.window

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import silverpoetry.rainium.design.LocalLiquidGlass
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.round
import androidx.core.graphics.createBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import silverpoetry.rainium.browser.WindowLayout
import silverpoetry.rainium.browser.WindowState
import silverpoetry.rainium.design.GlassSource
import silverpoetry.rainium.design.glassSource
import silverpoetry.rainium.design.WebRailOverhang
import silverpoetry.rainium.design.rememberGlassSource
import silverpoetry.rainium.design.supportsGlass
import silverpoetry.rainium.platform.BrowserViewport
import kotlin.math.roundToInt

/** Pick the layer immediately under the controls, independently of any popup capture.
 * A tablet with web immersion off still has a visible rail to sample. */
internal enum class ToolbarBackdrop { CONTENT, TOP_RAIL, FOOTER, NONE }

internal fun WindowLayout.toolbarBackdrop(home: Boolean, webWindow: Boolean, extendBottom: Boolean) = when {
    home -> ToolbarBackdrop.CONTENT
    floatingTop -> if (webWindow) ToolbarBackdrop.CONTENT else ToolbarBackdrop.TOP_RAIL
    tablet -> ToolbarBackdrop.NONE
    extendBottom -> ToolbarBackdrop.FOOTER
    else -> ToolbarBackdrop.CONTENT
}

/** A reserved footer is part of the layout even if glass is disabled. Never
 * let the first swipe race the initial Blink reply or affect the tablet rail. */
internal fun ToolbarBackdrop.holdsDockOpen(dock: Boolean, edge: PageEdge?) =
    dock && (this == ToolbarBackdrop.FOOTER || edge?.pendingLayout == true)

/** A graphics layer owned by exactly one tab and document. Never copy a
 * composite window, which would feed the controls back into their own blur. */
internal class DockBackdrop(
    private val layer: GlassSource,
    private val available: State<Boolean> = mutableStateOf(true),
    private val full: State<Boolean> = available,
    val updates: Channel<Unit> = Channel(Channel.CONFLATED),
    val sample: ((IntOffset, IntSize) -> Float?)? = null,
) {
    val source: GlassSource? get() = layer.takeIf { available.value }
    val popupSource: GlassSource? get() = layer.takeIf { full.value }
}

internal fun useWhiteInk(tone: Float, previous: Boolean) = tone < if (previous) .55f else .43f

/** Leave a dead band between thresholds so a moving edge cannot flicker. */
@Composable
internal fun pageInk(backdrop: DockBackdrop?, origin: IntOffset, area: IntSize): Color? {
    val sample = backdrop?.sample ?: return null
    if (!LocalLiquidGlass.current) return null
    val point by rememberUpdatedState(origin)
    val size by rememberUpdatedState(area)
    val white by produceState<Boolean?>(null, sample) {
        snapshotFlow { sample(point, size) }.collect { tone ->
            if (tone != null) value = useWhiteInk(tone, value ?: (tone < .49f))
        }
    }
    return white?.let { if (it) Color.White else Color.Black }
}

/** A small rank-one lattice samples each row and column stratum once.
 * A rectangular grid can hit the same line of type across the entire bar
 * and switch ink (and glass tint) on a one-pixel scroll. */
internal inline fun controlTone(pixel: (Float, Float) -> Int): Float {
    val count = 29
    var sum = 0
    for (i in 0 until count) {
        val color = pixel(((i * 12) % count + .5f) / count, (i + .5f) / count)
        sum += 54 * (color shr 16 and 255) + 183 * (color shr 8 and 255) + 19 * (color and 255)
    }
    return sum / (count * 256f * 255f)
}

private class Band(
    val pixels: Bitmap, val origin: IntOffset, val extent: IntSize, val full: Boolean,
) {
    val image = pixels.asImageBitmap()
    // Sample the existing CPU bitmap. No additional frame capture or bitmap copy.
    fun tone(at: IntOffset, size: IntSize): Float? {
        if (pixels.config == Bitmap.Config.HARDWARE || size.width <= 0 || size.height <= 0) return null
        val from = at - origin
        if (from.y + size.height / 2 !in 0 until extent.height) return null
        return controlTone { u, v ->
            val x = ((from.x + size.width * u) * pixels.width / extent.width).toInt().coerceIn(0, pixels.width - 1)
            val y = ((from.y + size.height * v) * pixels.height / extent.height).toInt().coerceIn(0, pixels.height - 1)
            pixels.getPixel(x, y)
        }
    }

    fun matches(other: Band): Boolean = origin == other.origin && extent == other.extent &&
        full == other.full && pixels.sameAs(other.pixels)
}

@Composable
internal fun rememberDockBackdrop(
    enabled: Boolean, browser: BrowserViewport, state: WindowState, homeVisible: Boolean, viewport: IntSize,
    bottomInset: Int, siteInset: Int, topInset: Int, overlayOnly: Boolean, expanded: Boolean, backdropUpdates: Channel<Unit>,
): DockBackdrop? {
    // Keep this observer above the early returns. A stopped activity removes
    // the drawing layer, but the foreground transition belongs to the document.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val hasStrip by rememberUpdatedState(enabled && !homeVisible && !overlayOnly && !expanded &&
        !state.showProgress && !state.awaitingFirstFrame && state.failure == null && supportsGlass())
    LaunchedEffect(lifecycle, backdropUpdates) {
        var initial = true
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (initial) {
                initial = false
                return@repeatOnLifecycle
            }
            // visibilitychange, focus and a deferred renderer commit can
            // produce different frames with no new gesture or scroll offset.
            // Reuse the single conflated reader. Never poll a stationary tab.
            repeat(4) { step ->
                delay(160L shl step)
                if (hasStrip) backdropUpdates.trySend(Unit)
            }
        }
    }
    if (!enabled || viewport.width <= 0 || viewport.height <= 0 || !supportsGlass()) return null
    if (homeVisible) {
        val source = rememberGlassSource()
        return remember(source) { DockBackdrop(source) }
    }
    if (state.failure != null || state.networkFailure != null || state.awaitingFirstFrame || state.extensionManager ||
        state.certificateWarning != null || state.address.isEmpty()) return null

    // A rail needs only the strip underneath it. Popups keep their larger
    // capture through the exit animation, without an extra sampling loop.
    val retained = remember(browser, state.selected, state.documentEpoch, overlayOnly) { mutableStateOf(false) }
    LaunchedEffect(retained, expanded) {
        if (!expanded && retained.value) delay(420)
        retained.value = expanded
    }
    val coverWindow = expanded || retained.value
    if (overlayOnly && !coverWindow) return null

    val density = LocalDensity.current.density
    val detailedStrip = LocalLiquidGlass.current
    return key(browser, state.selected, state.documentEpoch, state.appearanceRevision,
        viewport, density, bottomInset, siteInset, topInset, overlayOnly, detailedStrip) {
        var band by remember { mutableStateOf<Band?>(null) }
        var root by remember { mutableStateOf(IntOffset.Zero) }
        val backing = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 1f)
        val source = rememberGlassSource {
            // The surface can start below a tablet popup. Fill missing samples
            // in the backdrop only, so the actual controls cannot show through.
            drawRect(backing)
            band?.let { frame ->
                val origin = frame.origin - root
                val image = frame.image
                drawImage(image, dstOffset = origin, dstSize = frame.extent)
                // Never blend the sampled page into a different solid colour at
                // the system insets. Extend only the blur input, never page pixels.
                val edge = IntSize(image.width, 1)
                if (frame.full && origin.y > 0) drawImage(image, srcSize = edge,
                    dstOffset = IntOffset(origin.x, 0), dstSize = IntSize(frame.extent.width, origin.y))
                val bottom = origin.y + frame.extent.height
                val remaining = size.height.roundToInt() - bottom
                if (remaining > 0) drawImage(image, srcOffset = IntOffset(0, image.height - 1),
                    srcSize = edge, dstOffset = IntOffset(origin.x, bottom),
                    dstSize = IntSize(frame.extent.width, remaining))
            }
        }
        Spacer(Modifier.fillMaxSize().onGloballyPositioned { root = it.positionInWindow().round() }.glassSource(source))
        val ready = remember { derivedStateOf { band != null } }
        val complete = remember { derivedStateOf { band?.full == true } }
        val backdrop = remember(source, backdropUpdates) {
            DockBackdrop(source, ready, complete, backdropUpdates) { point, area -> band?.tone(point, area) }
        }

        DisposableEffect(backdrop) {
            onDispose { band = null }
        }
        // Same-document navigations can repeatedly update the URL without
        // replacing the surface. Keep its material while refreshing the strip.
        LaunchedEffect(lifecycle, backdrop, coverWindow, state.showProgress, state.address) {
            if (state.showProgress) return@LaunchedEffect
            suspend fun refresh(): Boolean {
                // Coalesce pointer events and native scroll notifications at
                // vsync. Keep events received during a copy for the next frame.
                withFrameNanos { backdrop.updates.tryReceive() }
                // A destroyed Surface may never complete an outstanding copy.
                // Do not strand the sole consumer or accept a late result on return.
                val frame = withTimeoutOrNull(450) {
                    pageBand(browser, density, bottomInset, siteInset, coverWindow, topInset, detailedStrip)
                } ?: return false
                // Settled scroll and load callbacks can describe the same frame.
                // Recycle only unpresented copies. RenderThread owns any published pixels.
                if (band?.matches(frame) == true) frame.pixels.recycle() else {
                    frame.pixels.prepareToDraw()
                    band = frame
                }
                // Root offsets may go quiet while Chromium keeps flinging an
                // inner surface. Request the next strip only after completing
                // this copy. Touch, offsets and fling share one vsync reader.
                if (!coverWindow && browser.isPageFlinging()) backdrop.updates.trySend(Unit)
                return true
            }
            // A pause/resume can fit between two compositions and leave all
            // keys unchanged. Cancel the outstanding copy on pause and start
            // with a fresh one even if the URL and layout did not change.
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                for (attempt in 0..3) {
                    if (refresh()) break
                    if (attempt < 3) delay(48)
                }
                // At most one copy and one trailing request. No timer while idle.
                for (event in backdrop.updates) {
                    if (!refresh()) {
                        delay(64)
                        refresh()
                    }
                }
            }
        }
        backdrop
    }
}

internal data class PageBandCrop(val top: Int, val depth: Int, val columns: Int, val rows: Int, val full: Boolean,
    val fromTop: Boolean = false) {
    val bottomPixels get() = when {
        full -> 0
        fromTop -> -depth
        else -> depth
    }
}

/** The native viewport already excludes siteInset. Use it once to locate the
 * visible edge in pane coordinates, never a second time in the native crop. */
internal fun pageBandCrop(width: Int, height: Int, density: Float, bottomInset: Int, siteInset: Int,
    full: Boolean, topInset: Int = 0, detailedStrip: Boolean = false): PageBandCrop? {
    val end = height - siteInset
    if (width < 2 || end < 2) return null
    // Include the dock, notices and blur kernel. Only popups need the full page.
    val fromTop = topInset > 0 && !full
    val depth = when {
        full -> end
        fromTop -> minOf(end, topInset + ((WebRailOverhang.value + 24f) * density).roundToInt(), 8192).coerceAtLeast(2)
        else -> minOf(end, bottomInset + (154 * density).roundToInt())
    }
    // A small liquid-glass strip needs more detail than a blurred menu backdrop.
    // Keep one bounded copy, without increasing the capture area or cadence.
    val detailed = detailedStrip && !full
    val scale = when {
        full -> density * 1.5f
        detailed -> (density / 1.5f).coerceAtLeast(1f)
        else -> density
    }
    val columns = (width / scale).roundToInt().coerceIn(1, if (detailed) 960 else 696)
    val rows = (depth / scale).roundToInt().coerceIn(1, if (full) 832 else if (detailed) 288 else 192)
    return PageBandCrop(if (fromTop) 0 else end - depth, depth, columns, rows, full, fromTop)
}

/** Blink can be a child surface absent from both Compose and Java PixelCopy. */
private suspend fun pageBand(browser: BrowserViewport, density: Float, bottomInset: Int, siteInset: Int,
    full: Boolean, topInset: Int, detailedStrip: Boolean): Band? {
    val pane = browser.view
    if (!pane.isShown) return null
    val width = pane.width
    val height = pane.height
    val crop = pageBandCrop(width, height, density, bottomInset, siteInset, full, topInset, detailedStrip) ?: return null
    val (top, depth, columns, rows) = crop
    val position = IntArray(2)
    pane.getLocationInWindow(position)
    val origin = IntOffset(position[0], position[1] + top)
    val extent = IntSize(width, depth)
    val frame = suspendCancellableCoroutine<Bitmap?> { continuation ->
        fun finish(image: Bitmap?) {
            continuation.resume(image) { _, undelivered, _ -> undelivered?.recycle() }
        }
        if (browser.requestPageBand(columns, rows, crop.bottomPixels, ::finish)) {
            return@suspendCancellableCoroutine
        }
        // Legacy ports may expose the actual page directly as a SurfaceView.
        // Never substitute the composite window which contains the controls.
        val surface = browser.pageEdgeSurface()
        if (surface == null || !surface.isShown || !surface.holder.surface.isValid) {
            finish(null)
            return@suspendCancellableCoroutine
        }
        surface.getLocationInWindow(position)
        val rect = Rect(0, 0, width, depth)
        rect.offset(origin.x - position[0], origin.y - position[1])
        if (rect.left < 0 || rect.top < 0 || rect.right > surface.width || rect.bottom > surface.height) {
            finish(null)
            return@suspendCancellableCoroutine
        }
        val sample = createBitmap(columns, rows)
        try {
            PixelCopy.request(surface, rect, sample, { status ->
                if (status == PixelCopy.SUCCESS && continuation.isActive && browser.pageEdgeSurface() === surface &&
                    surface.isShown && surface.holder.surface.isValid) finish(sample) else {
                    sample.recycle()
                    finish(null)
                }
            }, Handler(Looper.getMainLooper()))
        } catch (_: IllegalArgumentException) {
            sample.recycle()
            finish(null)
        }
    } ?: return null
    pane.getLocationInWindow(position)
    if (!pane.isShown || pane.width != width || pane.height != height ||
        origin.x != position[0] || origin.y != position[1] + top) {
        frame.recycle()
        return null
    }
    return Band(frame, origin, extent, full)
}
