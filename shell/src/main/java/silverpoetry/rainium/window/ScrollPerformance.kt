package silverpoetry.rainium.window

import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.PerformanceHintManager
import android.os.Process
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.Window
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToLong

/** Observe the whole Compose scroll chain, including nested lists, pagers and inertia.
 * No consumed pixels, synthetic vsync, affinity changes or per-row observers. */
@Composable
fun Modifier.scrollPerformance(window: Window?): Modifier {
    if (window == null || Build.VERSION.SDK_INT < 31) return this
    val owner = LocalLifecycleOwner.current
    val motion = remember(window, owner) { ScrollMotion() }
    LaunchedEffect(motion) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            motion.observe(window)
        }
    }
    return nestedScroll(motion)
}

// Bridge gaps between frames without posting or cancelling a timer on every delta.
private const val idleMillis = 120L

@RequiresApi(31)
private class ScrollMotion : NestedScrollConnection {
    private val starts = Channel<Unit>(Channel.CONFLATED)
    private var listening = false
    private var lastMove = 0L

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (listening && consumed != Offset.Zero) {
            val starting = lastMove == 0L
            lastMove = SystemClock.uptimeMillis()
            if (starting) starts.trySend(Unit)
        }
        return Offset.Zero
    }

    suspend fun observe(window: Window) {
        val uiThread = Process.myTid()
        val worker = HandlerThread("Scroll hints")
        var handler: Handler? = null
        listening = true
        try {
            for (start in starts) {
                val view = window.decorView
                val rate = view.display?.refreshRate ?: return
                if (!rate.isFinite() || rate <= 0f || !view.isHardwareAccelerated) return
                // Do not wait for Looper startup or contact the power service on the UI thread.
                val queue = handler ?: withContext(Dispatchers.IO) {
                    worker.start()
                    Handler(worker.looper)
                }.also { handler = it }
                val report = ScrollFrames(uiThread, (1_000_000_000.0 / rate).roundToLong())
                if (view.isAttachedToWindow) {
                    try {
                        window.addOnFrameMetricsAvailableListener(report, queue)
                    } catch (_: RuntimeException) {
                        // A window can lose its renderer during detachment.
                        return
                    }
                    try {
                        while (true) {
                            val remaining = lastMove + idleMillis - SystemClock.uptimeMillis()
                            if (remaining <= 0L) break
                            delay(remaining)
                        }
                    } finally {
                        report.stop()
                        try {
                            window.removeOnFrameMetricsAvailableListener(report)
                        } catch (_: RuntimeException) {
                            // Already detached. The worker must still close the session.
                        } finally {
                            queue.post { report.close() }
                        }
                    }
                }
                lastMove = 0L
            }
        } finally {
            listening = false
            lastMove = 0L
            starts.tryReceive()
            if (worker.isAlive) worker.quitSafely()
        }
    }
}

/** All session operations are serialized on the metrics looper. HWUI owns RenderThread
 * and GPU scheduling. Only account for actual UI work, excluding queue and fence waits. */
@RequiresApi(31)
private class ScrollFrames(private val tid: Int, private val period: Long) :
    Window.OnFrameMetricsAvailableListener {
    private var session: PerformanceHintManager.Session? = null
    private val cycles = ScrollCycles()
    private var target = 0L
    @Volatile private var closed = false

    fun stop() { closed = true }

    override fun onFrameMetricsAvailable(window: Window, frame: FrameMetrics, dropped: Int) {
        if (closed || frame.getMetric(FrameMetrics.FIRST_DRAW_FRAME) != 0L) return
        val budget = minOf(frame.getMetric(FrameMetrics.DEADLINE), period)
        val work = uiWorkNanos(frame.getMetric(FrameMetrics.INPUT_HANDLING_DURATION),
            frame.getMetric(FrameMetrics.ANIMATION_DURATION), frame.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION),
            frame.getMetric(FrameMetrics.DRAW_DURATION))
        if (!cycles.accept(frame.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP), budget, work)) return
        try {
            val active = session ?: run {
                val service = window.context.getSystemService(PerformanceHintManager::class.java)
                val created = service?.createHintSession(intArrayOf(tid), budget) ?: return close()
                session = created
                target = budget
                created
            }
            if (budget != target) {
                active.updateTargetWorkDuration(budget)
                target = budget
            }
            active.reportActualWorkDuration(work)
        } catch (_: RuntimeException) {
            // OEM service unavailability must never interrupt input or drawing.
            close()
        }
    }

    fun close() {
        closed = true
        try { session?.close() } catch (_: RuntimeException) { /* service already gone */ }
        session = null
    }
}

/** Some renderers deliver multiple callbacks per intended vsync. ADPF expects
 * exactly one work sample per UI cycle, even if HWUI resubmits that frame. */
internal class ScrollCycles {
    private var previous = 0L

    fun accept(vsync: Long, budget: Long, work: Long): Boolean {
        if (budget <= 0L || work <= 0L || vsync <= previous) return false
        previous = vsync
        return true
    }
}

internal fun uiWorkNanos(input: Long, animation: Long, layout: Long, draw: Long): Long =
    if (input < 0L || animation < 0L || layout < 0L || draw < 0L) 0L else input + animation + layout + draw
