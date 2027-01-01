package silverpoetry.rainium.player

import android.content.Context
import silverpoetry.rainium.browser.DirectMedia
import android.os.Handler
import android.os.Looper
import android.view.Surface
import silverpoetry.rainium.browser.VideoHandoff

data class PlayerFrame(val width: Int, val height: Int, val duration: Int,
    val position: Int, val paused: Boolean, val volume: Float, val speed: Float, val boosted: Boolean, val buffered: Int,
    val waiting: Boolean, val muted: Boolean)

internal interface PlaybackControls : PlayerControls {
    fun output(surface: Surface?)
    fun toggle()
    fun mute()
    fun allowPlayback(allowed: Boolean)
}

/** Commands shared by the native decoder, page video and system media controls. */
interface PlayerControls : AutoCloseable {
    fun seek(position: Int)
    fun setPlaying(playing: Boolean)
    fun beginVolume(): Float?
    fun volume(level: Float?, commit: Boolean): Float?
    fun speed(percent: Int)
    fun boost(pressed: Boolean, percent: Int = 200)
}

class NativePlayback(
    private val context: Context,
    private val lease: VideoHandoff,
    private val render: (PlayerFrame) -> Unit,
    private val finished: (Boolean) -> Unit,
) : PlayerControls {
    private val main = Handler(Looper.getMainLooper())
    private var active: PlaybackControls? = null
    private var closed = false
    private var allowed = true
    private var output: Surface? = null
    fun output(surface: Surface?) {
        output = surface
        active?.output(surface)
    }
    private val timeout = Runnable { cancel(true) }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun start(surface: Surface) {
        output = surface
        main.postDelayed(timeout, 15000)
        lease.source { media ->
            if (closed || active != null) return@source
            main.removeCallbacks(timeout)
            if (media == null) return@source cancel(true)
            val player = MediaPlayback(context, lease, render, finished)
            active = player
            player.allowPlayback(allowed)
            player.start(media, output)
        }
    }

    override fun seek(position: Int) { active?.seek(position) }
    fun toggle() { active?.toggle() }
    override fun setPlaying(playing: Boolean) { active?.setPlaying(playing) }
    fun mute() { active?.mute() }
    override fun beginVolume() = active?.beginVolume()
    override fun volume(level: Float?, commit: Boolean) = active?.volume(level, commit)
    fun allowPlayback(value: Boolean) {
        allowed = value
        active?.allowPlayback(value)
    }
    override fun speed(percent: Int) { active?.speed(percent) }
    override fun boost(pressed: Boolean, percent: Int) { active?.boost(pressed, percent) }

    private fun cancel(failed: Boolean) {
        if (closed) return
        closed = true
        main.removeCallbacks(timeout)
        active?.let { it.close(); return }
        lease.release(null, true)
        finished(failed)
    }

    override fun close() = cancel(false)
}
