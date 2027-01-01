package silverpoetry.rainium.window

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.suspendCancellableCoroutine
import silverpoetry.rainium.design.GlassSource
import silverpoetry.rainium.design.glassSource
import silverpoetry.rainium.design.rememberGlassSource
import silverpoetry.rainium.design.supportsGlass
import silverpoetry.rainium.platform.VideoPresentation
import silverpoetry.rainium.player.PlayerFrame
import kotlin.math.roundToInt

// Layout never depends on a frame being available. Only the background
// blur preference owns sampling. The lens is a separate material property.
internal fun needsPlaybackBackdrop(blur: Boolean, hidden: Boolean, controls: Boolean, panel: PlayerPanel?) =
    blur && !hidden && when (panel) {
        null -> controls
        PlayerPanel.QUICK, PlayerPanel.SPEED -> true
        PlayerPanel.EDIT, PlayerPanel.DETAILS -> false
    }

@Composable
internal fun playbackBackdropEnabled(options: BrowserPreferences, hidden: Boolean, controls: Boolean, panel: PlayerPanel?) =
    needsPlaybackBackdrop(options[Option.DOCK_BLUR], hidden, controls, panel) && supportsGlass()

/** Mirror the actual viewport, including letterboxing and centered crop. */
internal fun Picture.backdropBounds(w: Int, h: Int): Pair<IntOffset, IntSize> {
    val (vw, vh) = viewport(w, h)
    val (x, y) = cropScale(vw, vh)
    val extent = IntSize((vw * x).roundToInt(), (vh * y).roundToInt())
    return IntOffset(((w - extent.width) / 2f).roundToInt(), ((h - extent.height) / 2f).roundToInt()) to extent
}

/** Chromium's compositor lives outside Compose. Share one small, transient
 * image across visible controls. Never copy a tab or the activity window. */
@Composable
internal fun documentBackdrop(player: VideoPresentation, picture: Picture, frames: State<PlayerFrame?>,
    width: Int, height: Int): GlassSource? = key(player, picture, width, height) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    val ready by remember { derivedStateOf { image != null } }
    val (origin, extent) = remember { picture.backdropBounds(width, height) }
    val source = rememberGlassSource {
        drawRect(Color.Black)
        image?.let { drawImage(it, dstOffset = origin, dstSize = extent) }
    }
    Spacer(Modifier.fillMaxSize().glassSource(source))
    LaunchedEffect(lifecycle, frames) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                // A paused presentation needs one sample per seek, never a polling loop.
                snapshotFlow { frames.value?.let { if (it.paused || it.waiting) it.position else -1 } }
                    .collectLatest { position ->
                        if (position == null) return@collectLatest
                        var misses = 0
                        do {
                            val frame = suspendCancellableCoroutine<Bitmap?> { pending ->
                                player.readBackdrop { result ->
                                    pending.resume(result) { _, undelivered, _ -> undelivered?.recycle() }
                                }
                            }
                            if (frame != null) {
                                image = frame.asImageBitmap()
                                misses = 0
                                if (position >= 0) break
                            } else if (++misses >= 3) {
                                image = null
                                break
                            }
                            delay(150L)
                        } while (true)
                    }
            } finally {
                image = null
            }
        }
    }
    source.takeIf { ready }
}
