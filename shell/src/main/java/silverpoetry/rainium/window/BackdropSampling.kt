package silverpoetry.rainium.window

import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** One owner per copy, including cancellation during dispatch or while leaving the timeout.
 * A compositor destroyed on screen-off may never reply, or reply after its replacement. */
internal suspend fun <T : Any> awaitBackdropCopy(
    discard: (T) -> Unit, timeoutMs: Long = 450, request: ((T?) -> Unit) -> Unit,
): T? {
    var received: T? = null
    try {
        val completed = withTimeoutOrNull(timeoutMs) {
            received = suspendCancellableCoroutine { continuation ->
                request { value ->
                    continuation.resume(value) { _, undelivered, _ -> undelivered?.let(discard) }
                }
            }
            true
        }
        return if (completed == true) received.also { received = null } else null
    } finally {
        received?.let(discard)
    }
}

/** Limit readbacks by frame start time, never add a fixed sleep to a slow copy.
 * Wait on vsync when the decoder is running, back off only while its surface is absent. */
internal suspend fun <T : Any> samplePlayback(
    still: Boolean,
    read: suspend () -> T?,
    nextFrame: suspend () -> Long = { withFrameNanos { it } },
    present: (T) -> Unit,
) {
    var earliest = Long.MIN_VALUE
    var misses = 0
    while (true) {
        val now = nextFrame()
        if (now < earliest) continue
        val frame = read()
        if (frame == null) {
            delay(32L shl misses)
            misses = (misses + 1).coerceAtMost(3)
            continue
        }
        present(frame)
        if (still) return
        misses = 0
        // Allow one millisecond of jitter at 30/60/90/120 Hz.
        earliest = now + 32_000_000L
    }
}
