package silverpoetry.rainium.window

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.Composable
import silverpoetry.rainium.player.PlayerControls
import silverpoetry.rainium.player.PlayerFrame
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

internal data class SeekPreview(val start: Int, val target: Int) {
    val delta get() = target - start
}

/** Measure from the initial frame. The first tenth of the screen stays precise.
 * A sustained swipe accelerates with the clip length and can reach either endpoint
 * before the system gesture margin. Reversing the stroke reverses the same curve. */
internal fun previewSeek(start: Int, duration: Int, fraction: Float): SeekPreview {
    require(duration > 0 && fraction.isFinite())
    val origin = start.coerceIn(0, duration - 1)
    val distance = abs(fraction.toDouble()).coerceAtMost(1.0)
    val precise = minOf(120_000, duration)
    val fast = ((distance - .1) / .8).coerceIn(0.0, 1.0)
    val extra = if (duration > precise) (duration - precise * .9) * fast * fast * fast else 0.0
    val change = (precise * distance + extra).roundToLong()
    val next = if (fraction < 0f) origin - change else origin + change
    return SeekPreview(origin, next.coerceIn(0L, duration - 1L).toInt())
}

internal enum class Slide { TAP, SEEK, BRIGHTNESS, VOLUME, CANCEL }

/** Reserve the centre of the screen for navigation and ordinary page gestures. */
internal fun direction(x: Float, y: Float, startX: Float, width: Float,
    leftSafe: Float = 0f, rightSafe: Float = 0f): Slide {
    if (width <= leftSafe + rightSafe || startX <= leftSafe || startX >= width - rightSafe) return Slide.CANCEL
    if (abs(x) > abs(y)) return Slide.SEEK
    val usable = width - leftSafe - rightSafe
    val fraction = (startX - leftSafe) / usable
    return when {
        fraction <= .20f -> Slide.BRIGHTNESS
        fraction >= .80f -> Slide.VOLUME
        else -> Slide.CANCEL
    }
}

internal data class PlayerGestureInsets(val left: Float, val right: Float, val bottom: Float)

@Composable
internal fun rememberPlayerGestureInsets(): PlayerGestureInsets {
    val density = LocalDensity.current
    val system = WindowInsets.systemGestures
    return with(density) {
        val margin = 8.dp.toPx()
        PlayerGestureInsets(
            left = system.getLeft(this, LayoutDirection.Ltr) + margin,
            right = system.getRight(this, LayoutDirection.Ltr) + margin,
            bottom = maxOf(32.dp.toPx(), system.getBottom(this).toFloat()),
        )
    }
}

internal fun levelAt(start: Float, fraction: Float, brightness: Boolean) =
    (start - fraction).coerceIn(if (brightness) .05f else 0f, 1f)

/** Only two completed taps in the same part of this viewport count as playback input. */
internal data class PlayerTap(val time: Long, val x: Float, val y: Float) {
    fun followedBy(next: PlayerTap, min: Long, max: Long, radius: Float): Boolean {
        val dx = next.x - x
        val dy = next.y - y
        return (next.time - time) in min..max && dx * dx + dy * dy <= radius * radius
    }
}

internal fun Modifier.playerGestures(player: PlayerControls, frame: () -> PlayerFrame?,
    brightness: PlayerBrightness?, chrome: PlayerChrome, options: BrowserPreferences, feedback: (String?) -> Unit,
    preview: (SeekPreview?) -> Unit, systemInsets: PlayerGestureInsets) = pointerInput(player, brightness, systemInsets) {
    coroutineScope {
        var first: PlayerTap? = null
        var pending: Job? = null
        awaitEachGesture {
            val down = awaitFirstDown()
            val prior = first
            first = null
            val second = prior != null && pending?.isActive == true && prior.followedBy(
                PlayerTap(down.uptimeMillis, down.position.x, down.position.y),
                viewConfiguration.doubleTapMinTimeMillis, viewConfiguration.doubleTapTimeoutMillis, 48.dp.toPx(),
            )
            pending?.cancel()
            pending = null
            // Leave the home swipe to Android even when its handle is hidden.
            if (down.position.y >= size.height - systemInsets.bottom) return@awaitEachGesture
            val initial = frame() ?: return@awaitEachGesture
            val width = size.width.coerceAtLeast(1)
            val height = size.height.coerceAtLeast(1)
            val slop = viewConfiguration.touchSlop
            val moved = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                var axis: Slide? = null
                while (axis == null) {
                    val change = awaitPointerEvent().changes.singleOrNull() ?: return@withTimeoutOrNull Slide.CANCEL
                    if (change.id != down.id || change.isConsumed) return@withTimeoutOrNull Slide.CANCEL
                    val distance = change.position - down.position
                    if (!change.pressed) return@withTimeoutOrNull if (distance.getDistance() <= slop) Slide.TAP else Slide.CANCEL
                    if (distance.getDistance() > slop) {
                        axis = direction(distance.x, distance.y, down.position.x, width.toFloat(),
                            systemInsets.left, systemInsets.right)
                    }
                }
                axis
            }
            if (moved == Slide.TAP) {
                val up = currentEvent.changes.singleOrNull() ?: return@awaitEachGesture
                if (second) {
                    val current = frame() ?: return@awaitEachGesture
                    player.setPlaying(current.paused)
                    chrome.show()
                } else {
                    first = PlayerTap(up.uptimeMillis, up.position.x, up.position.y)
                    // A toolbar appearing on the first release must not steal the second tap.
                    val timeout = viewConfiguration.doubleTapTimeoutMillis
                    pending = launch {
                        delay(timeout)
                        if (!initial.paused && frame()?.paused == false && !chrome.touched) chrome.toggle()
                    }
                }
            } else if (moved == null && options[Option.BOOST] && !initial.paused && frame()?.paused == false) {
                try {
                    player.boost(true)
                    waitForUpOrCancellation()
                } finally { player.boost(false) }
            } else if (moved == Slide.VOLUME || moved == Slide.BRIGHTNESS) {
                val light = moved == Slide.BRIGHTNESS
                if ((light && (brightness == null || !options[Option.BRIGHTNESS])) ||
                    (!light && !options[Option.VOLUME])) return@awaitEachGesture
                val previous = brightness?.current()
                val start = if (light) checkNotNull(brightness).startLevel() else player.beginVolume()
                var committed = false
                try {
                    while (true) {
                        val change = currentEvent.changes.singleOrNull() ?: break
                        if (change.id != down.id || change.isConsumed || size.width != width || size.height != height) break
                        val value = levelAt(start ?: 0f, (change.position.y - down.position.y) / height, light)
                        change.consume()
                        val applied = when {
                            light -> value.also { brightness?.apply(it) }
                            start == null -> null
                            else -> player.volume(value, !change.pressed)
                        }
                        feedback(if (applied == null) "请在设备上调节音量"
                            else (if (light) "亮度 " else "音量 ") + (applied * 100).roundToInt() + "%")
                        if (!change.pressed) {
                            committed = true
                            break
                        }
                        awaitPointerEvent()
                    }
                } finally {
                    if (!committed) {
                        if (light) brightness?.apply(checkNotNull(previous)) else player.volume(null, false)
                    }
                    feedback(null)
                }
            } else if (moved == Slide.SEEK && initial.duration > 0 && options[Option.SCRUB]) {
                try {
                    while (true) {
                        val change = currentEvent.changes.singleOrNull() ?: break
                        if (change.id != down.id || change.isConsumed || size.width != width) break
                        val distance = change.position.x - down.position.x
                        val next = previewSeek(initial.position, initial.duration, distance / width)
                        change.consume()
                        if (!change.pressed) {
                            if (next.delta != 0) player.seek(next.target)
                            break
                        }
                        preview(next)
                        awaitPointerEvent()
                    }
                } finally { preview(null) }
            }
        }
    }
}
