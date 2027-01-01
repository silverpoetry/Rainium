package silverpoetry.rainium.player

import android.content.Context
import silverpoetry.rainium.browser.DocumentFrame
import silverpoetry.rainium.browser.DocumentPlayer
import silverpoetry.rainium.browser.DocumentPlayer.Operation

/** One foreground document owns its decoder. Only the media clock and playback controls cross the boundary. */
class DocumentPlayback(
    context: Context,
    private val player: DocumentPlayer,
    private val render: (PlayerFrame) -> Unit,
    private val leave: () -> Unit,
) : PlayerControls {
    private val volume = SessionVolume.create(context)
    private var revision = 0L
    private var muted = true
    private var closed = false

    fun command(operation: Operation, value: Int = 0, complete: (Boolean) -> Unit = {}) {
        if (closed) return complete(false)
        val ticket = ++revision
        player.command(operation, value.coerceAtLeast(0)) { frame ->
            // An earlier status reply must not rewind a seek or undo a later button press.
            if (!closed && ticket == revision && frame != null) present(frame)
            complete(!closed && (frame != null || ticket != revision))
        }
    }

    private fun present(frame: DocumentFrame) {
        muted = frame.muted
        render(PlayerFrame(frame.width, frame.height, frame.duration, frame.position, frame.paused,
            volume.level, frame.speed, frame.boosted, frame.buffered, frame.waiting, muted))
    }

    override fun beginVolume(): Float? {
        volume.initialize(muted)
        return volume.begin()
    }

    override fun volume(level: Float?, commit: Boolean): Float? {
        val result = volume.change(level, commit)
        if (commit && result != null && muted && !volume.silent) command(Operation.UNMUTE)
        return result
    }

    override fun speed(percent: Int) = command(Operation.SPEED, percent)
    override fun boost(pressed: Boolean, percent: Int) =
        command(if (pressed) Operation.BOOST else Operation.RELEASE, percent)
    override fun seek(position: Int) = command(Operation.SEEK, position)
    override fun setPlaying(playing: Boolean) = command(if (playing) Operation.PLAY else Operation.PAUSE)

    override fun close() {
        if (closed) return
        closed = true
        player.close()
        leave()
    }
}
