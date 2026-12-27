package silverpoetry.rainium.player

import android.content.Context
import android.media.AudioManager
import android.os.Build
import kotlin.math.roundToInt

internal interface MediaStream {
    val range: IntRange
    var index: Int
}

internal class AndroidMediaStream(private val audio: AudioManager) : MediaStream {
    override val range: IntRange get() {
        if (audio.isVolumeFixed) return 0..0
        val minimum = if (Build.VERSION.SDK_INT >= 28) audio.getStreamMinVolume(AudioManager.STREAM_MUSIC) else 0
        return minimum..audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    }
    override var index: Int
        get() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        set(value) { audio.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0) }
}

/** Gesture values are device volume steps. Only an explicit swipe writes to Android.
 * The decoder has exactly two gains, silent or unity. */
internal class SessionVolume(private val stream: MediaStream) {
    private var range = 0..0
    private var start = 0
    private var last = 0
    private var active = false
    private var wasSilent = false
    var silent = false
        private set
    var level = 0f
        private set
    val gain get() = if (silent) 0f else 1f

    fun initialize(muted: Boolean) {
        silent = muted
        refresh()
    }

    fun toggle() { silent = !silent }

    private fun fraction(index: Int) = ((index - range.first).toFloat() /
        (range.last - range.first).coerceAtLeast(1)).coerceIn(0f, 1f)

    fun refresh() {
        if (active) return
        try {
            range = stream.range
            last = stream.index
            level = fraction(last)
        } catch (_: SecurityException) {
            range = 0..0
        }
    }

    fun begin(): Float? {
        refresh()
        if (range.last <= range.first || last !in range) return null
        start = last
        wasSilent = silent
        active = true
        return level
    }

    fun change(value: Float?, commit: Boolean): Float? {
        if (!active) return null
        try {
            if (value == null) silent = wasSilent
            val wanted = if (value == null) start else
                range.first + (value.coerceIn(0f, 1f) * (range.last - range.first)).roundToInt()
            if (wanted != last) {
                // A route change or a hardware key wins over an in-flight gesture.
                if (stream.range != range || stream.index != last) {
                    active = false
                    refresh()
                    return null
                }
                stream.index = wanted
                last = stream.index
                level = fraction(last)
                if (value != null && last > range.first) silent = false
            }
            return level
        } catch (_: SecurityException) {
            active = false
            return null
        } finally {
            if (value == null || commit) active = false
        }
    }

    companion object {
        // GN and Gradle host the same user-facing player. Keep harness-only
        // packages off the device audio service.
        fun deviceAudio(packageName: String): Boolean = when (packageName) {
            "silverpoetry.rainium", "silverpoetry.rainium.browser",
            "silverpoetry.rainium.source", "silverpoetry.rainium.review" -> true
            else -> false
        }

        fun create(context: Context): SessionVolume {
            // Diagnostics must not change the device's output or interrupt other apps.
            val stream = if (deviceAudio(context.packageName)) {
                AndroidMediaStream(context.getSystemService(AudioManager::class.java))
            } else object : MediaStream {
                override val range = 0..100
                override var index = 0
            }
            return SessionVolume(stream)
        }
    }
}
