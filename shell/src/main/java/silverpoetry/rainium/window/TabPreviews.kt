package silverpoetry.rainium.window

import android.graphics.Bitmap
import android.view.PixelCopy
import android.view.View
import android.view.Window
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.platform.BrowserViewport
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Epochs change on activation too. Check them during capture and same-tab reloads,
 * but compare the actual URL on reselect, even when two addresses have the same hash. */
@ConsistentCopyVisibility
internal data class PreviewOwner private constructor(
    val tab: TabInfo, val home: Boolean, private val address: String,
    private val epoch: Long, private val appearance: Int,
) {
    companion object {
        fun from(state: WindowState): PreviewOwner? {
            val tab = state.selected ?: return null
            if (tab.mode != BrowsingMode.REGULAR || state.awaitingFirstFrame || state.failure != null ||
                state.networkFailure != null || state.certificateWarning != null || state.extensionManager ||
                !state.home && state.address.isBlank()) return null
            return PreviewOwner(tab, state.home, state.address, state.documentEpoch, state.appearanceRevision)
        }
    }

    fun valid(state: WindowState, previous: PreviewOwner?, selected: PreviewOwner?): Boolean {
        if (state.appearanceRevision != appearance || tab !in state.tabs) return false
        if (state.selected != tab) return true
        return selected != null && selected.home == home && selected.address == address &&
            (previous?.tab != tab || previous == selected)
    }

    fun matchesBackground(state: WindowState, matches: (TabId, String) -> Boolean): Boolean {
        if (state.selected == tab) return true
        // The source model omits titles and origins only for local homes.
        return if (home) tab.id !in state.titles && tab.id !in state.origins else matches(tab.id, address)
    }
}

/** Compare on an existing capture request. A clock tick never initiates a capture. */
internal class HomePreviewStamp(val layout: Any, private val viewport: Rect, capturedAt: Long) {
    private val minute = capturedAt / 60_000L
    fun matches(current: Any, rect: Rect, now: Long) =
        layout === current && viewport == rect && minute == now / 60_000L
}

/** Per window, RAM only. Published frames can still be in use by a drawing layer after eviction. */
internal class TabPreviews {
    private class Frame(val owner: PreviewOwner, val image: ImageBitmap, val home: HomePreviewStamp?) {
        val bytes = image.asAndroidBitmap().allocationByteCount
    }

    private var frames by mutableStateOf<Map<TabId, Frame>>(emptyMap())
    private var owner: PreviewOwner? = null
    private var selected: TabInfo? = null
    private var tabs: List<TabInfo>? = null
    private var appearance = 0
    var viewport by mutableStateOf(Rect.Zero)
    var homeLayout: Any = Any()
    operator fun get(id: TabId) = frames[id]?.image

    fun update(state: WindowState) {
        val next = PreviewOwner.from(state)
        val old = owner
        if (old == next && selected == state.selected && tabs === state.tabs && appearance == state.appearanceRevision) return
        if (old != next) owner = next
        selected = state.selected
        tabs = state.tabs
        appearance = state.appearanceRevision
        if (frames.isNotEmpty()) frames = frames.filterValues { it.owner.valid(state, old, next) }
    }

    /** At most eight exact model lookups, only with the overview on screen. */
    fun checkBackground(state: WindowState, browser: BrowserViewport) {
        if (frames.isNotEmpty()) frames = frames.filterValues {
            it.owner.matchesBackground(state, browser::matchesDocument)
        }
    }

    /** One small in-memory card per visited document. No timer for background tabs. */
    suspend fun capture(state: WindowState, browser: BrowserViewport, window: Window?, root: View,
                        warm: Boolean = false) {
        val source = owner ?: return
        val rect = viewport
        if (source != PreviewOwner.from(state) || rect.width < 1 || rect.height < 1) return
        val now = if (source.home) System.currentTimeMillis() else 0L
        if (warm) frames[source.tab.id]?.let {
            if (!source.home || it.home?.matches(homeLayout, rect, now) == true) return
        }
        val home = if (source.home) HomePreviewStamp(homeLayout, rect, now) else null
        // The home transition uses the live layer at display resolution.
        // Its snapshot is only ever drawn at resting card size.
        val budget = when {
            warm -> 144_000f
            source.home -> 640_000f
            else -> 1_600_000f
        }
        val scale = minOf(1f, sqrt(budget / (rect.width * rect.height)))
        val width = (rect.width * scale).roundToInt().coerceAtLeast(1)
        val height = (rect.height * scale).roundToInt().coerceAtLeast(1)
        fun current() = owner === source && viewport == rect && root.isShown &&
            (home == null || home.layout === homeLayout)
        if (!current()) return
        // An existing card belongs to this exact document. Replace it atomically.
        val id = source.tab.id
        val result = CompletableDeferred<Bitmap?>()
        fun complete(image: Bitmap?) {
            if (!result.complete(image)) image?.recycle()
        }
        val pixels = try {
            // ThinWebView can place child surfaces outside the Java SurfaceView buffer.
            // A native null result is definitive. Never substitute its empty parent surface.
            if (source.home || !browser.requestTabPreview(width, height, ::complete)) {
                val handler = root.handler ?: return
                val image = withContext(Dispatchers.Default) { createBitmap(width, height) }
                if (!current()) { image.recycle(); return }
                val callback = PixelCopy.OnPixelCopyFinishedListener { status ->
                    if (status == PixelCopy.SUCCESS) complete(image)
                    else { image.recycle(); complete(null) }
                }
                try {
                    if (source.home && window != null) {
                        val offset = IntArray(2)
                        root.getLocationInWindow(offset)
                        val region = android.graphics.Rect(rect.left.roundToInt(), rect.top.roundToInt(),
                            rect.right.roundToInt(), rect.bottom.roundToInt())
                        region.offset(offset[0], offset[1])
                        PixelCopy.request(window, region, image, callback, handler)
                    } else {
                        val surface = if (source.home) null else browser.previewSurface()
                        if (surface == null || !surface.isShown || !surface.holder.surface.isValid) {
                            image.recycle()
                            return
                        }
                        val region = android.graphics.Rect(0, 0, minOf(surface.width, rect.width.roundToInt()),
                            minOf(surface.height, rect.height.roundToInt()))
                        PixelCopy.request(surface, region, image, callback, handler)
                    }
                } catch (_: IllegalArgumentException) { image.recycle(); return }
            }
            withTimeoutOrNull(96) { result.await() }
        } finally {
            result.cancel()
        } ?: return
        if (!current() || pixels.allocationByteCount > 32 * 1024 * 1024) { pixels.recycle(); return }
        val next = LinkedHashMap(frames)
        next.remove(id)
        var bytes = next.values.sumOf { it.bytes }
        while (next.isNotEmpty() && (next.size >= 8 || bytes + pixels.allocationByteCount > 32 * 1024 * 1024)) {
            bytes -= checkNotNull(next.remove(next.keys.first())).bytes
        }
        pixels.prepareToDraw()
        next[id] = Frame(source, pixels.asImageBitmap(), home)
        frames = next
    }
}
