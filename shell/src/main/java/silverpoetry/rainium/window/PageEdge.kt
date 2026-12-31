package silverpoetry.rainium.window

import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import silverpoetry.rainium.browser.ViewportEdges
import silverpoetry.rainium.browser.WindowState
import silverpoetry.rainium.platform.BrowserViewport
import kotlin.coroutines.resume

internal data class PageEdge(val top: Color?, val bottom: Color?, val fixedBottom: Boolean = false,
    val pendingLayout: Boolean = false, val separateScroller: Boolean = false) {
    // A promoted root still reports viewport offsets, but its paint is clipped.
    val reserveBottom get() = separateScroller || fixedBottom
    val darkIcons get() = top?.let { it.luminance() >= .179f }
}

/**
 * A paint, a hit test and a theme-color update can describe different stages
 * of the same layout. Keep the last confirmed bottom material until a new
 * high-contrast color or attachment has survived several independent reads.
 * One instance belongs to one document. Never retain a bitmap or a URL here.
 */
internal class FooterAppearance {
    private data class Sample(val color: Color, val fixed: Boolean) {
        val light = color.luminance()
        fun compatible(other: Sample) = fixed == other.fixed &&
            kotlin.math.abs(light - other.light) < .24f && (light >= .179f) == (other.light >= .179f)
    }

    private var current: Sample? = null
    private var candidate: Sample? = null
    private var since = 0L
    private var last = 0L
    val pending get() = candidate != null

    fun update(edges: ViewportEdges, now: Long): PageEdge {
        val next = Sample(Color(edges.bottom), edges.fixedBottom)
        val accepted = current
        val waiting = candidate
        if (accepted == null || accepted.compatible(next)) {
            current = next
            candidate = null
        } else if (waiting == null || !waiting.compatible(next) || now - last > 160) {
            candidate = next
            since = now
        } else if (now - since >= 176) {
            current = next
            candidate = null
        }
        last = now
        val stable = checkNotNull(current)
        return PageEdge(Color(edges.top), stable.color, stable.fixed, separateScroller = edges.separateScroller)
    }

    fun interrupt() { candidate = null }
}

/** A tab can publish a provisional address while its previous page is still
 * on screen. Bridge that interval with a color only, never pixels or layout. */
@Composable
internal fun pageEdge(browser: BrowserViewport, state: WindowState, allowed: Boolean,
    observing: Boolean, viewport: androidx.compose.ui.unit.IntSize,
    backdropUpdates: SendChannel<Unit>): PageEdge? {
    if (!allowed || state.home || state.failure != null || state.networkFailure?.replacePage == true ||
        state.extensionManager) return null

    var previous by remember(browser, state.selected) { mutableStateOf<Color?>(null) }
    var colors by remember(browser, state.selected, state.documentEpoch) {
        mutableStateOf(PageEdge(null, null))
    }
    val footer = remember(browser, state.selected, state.documentEpoch) { FooterAppearance() }
    var exhausted by remember(browser, state.selected, state.documentEpoch) { mutableStateOf(false) }
    val ready = observing && !state.awaitingFirstFrame && !state.showProgress && state.address.isNotEmpty()
    LaunchedEffect(browser, backdropUpdates, viewport, state.selected, state.documentEpoch,
        state.address, state.appearanceRevision, state.loading, ready) {
        if (!ready) return@LaunchedEffect
        val frames = Channel<Unit>(Channel.CONFLATED)
        val observer = browser.observeEdgeFrames { frames.trySend(Unit) }
        try {
            // The layout probe never forces a lifecycle update. Only a qualified
            // cover may need a bounded pair of rows, never a full screen copy.
            suspend fun refresh() {
                repeat(4) { attempt ->
                    if (attempt > 0) delay(24L shl (attempt - 1))
                    val result = withTimeoutOrNull(450) {
                        suspendCancellableCoroutine<ViewportEdges?> { reply ->
                            browser.readViewportEdges { value ->
                                if (reply.isActive) reply.resume(value)
                            }
                        }
                    } ?: return@repeat
                    colors = footer.update(result, android.os.SystemClock.elapsedRealtime())
                    previous = colors.top
                    if (!footer.pending) backdropUpdates.trySend(Unit)
                    return
                }
                // A non-HTML document may never supply page edges. Release
                // the transient backdrop after the bounded paint retries.
                footer.interrupt()
                // Bitmap readback remains valid for pages without DOM edges.
                backdropUpdates.trySend(Unit)
                if (!state.loading) exhausted = true
            }
            refresh()
            var trailing = 0
            // Input, foreground and first paint often precede the site's
            // response. One quiet trailing read catches delayed DOM updates.
            // New signals share the same reader and restart this deadline.
            var settle = true
            while (true) {
                // Confirm a single lasting change even if the site stops painting.
                // Bound trailing work so an idle page never starts a polling loop.
                if (footer.pending && trailing < 5) {
                    delay(52)
                    trailing = if (frames.tryReceive().isSuccess) 0 else trailing + 1
                } else {
                    if (settle && withTimeoutOrNull(560) { frames.receive() } == null) {
                        settle = false
                    } else {
                        if (!settle) frames.receive()
                        settle = true
                        delay(48)
                        frames.tryReceive()
                    }
                    trailing = 0
                }
                refresh()
            }
        } finally {
            footer.interrupt()
            observer?.close()
            frames.close()
        }
    }
    // A provisional URL or cached origin is not evidence that the new
    // document painted this frame. Keep the outgoing edge until the handoff.
    val top = colors.top ?: if (state.showProgress || state.awaitingFirstFrame) previous
        else state.firstFrameTopArgb?.let { Color(it) } ?: previous
    if (top == null && (exhausted || state.address.isEmpty() && !state.loading && !state.awaitingFirstFrame)) return null
    // A provisional top color says nothing about a new document's footer.
    // After bounded retries allow unsupported documents to scroll normally.
    return colors.copy(top = top, pendingLayout = colors.bottom == null && !exhausted)
}
