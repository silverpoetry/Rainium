package silverpoetry.rainium.browser

import java.util.UUID

/** An opaque capability for one playback instance. No URL or native handle crosses this boundary. */
data class PageVideo(val token: UUID, val paused: Boolean, val speed: Double, val seekable: Boolean,
    val transferable: Boolean = false, val externalOrigin: MediaOrigin? = null, val playerOnly: Boolean = false,
    val candidateCount: Int = 1) {
    init { require(speed.isFinite() && speed > 0) }
    fun accepts(action: VideoAction): Boolean = if (playerOnly) action == VideoAction.DISMISS else when (action) {
        VideoAction.PLAY -> paused
        VideoAction.PAUSE -> !paused
        VideoAction.REWIND, VideoAction.FORWARD -> seekable
        else -> true
    }
}

enum class VideoAction(val percent: Int = 0) {
    PAUSE, PLAY, REWIND, FORWARD, DISMISS,
    SLOW(75), NORMAL(100), BRISK(125), FAST(150), FASTER(175), DOUBLE(200), RAPID(250), TRIPLE(300);

    val rateLabel get() = (percent / 100f).toString().removeSuffix(".0") + "×"
    companion object {
        val speeds = entries.filter { it.percent > 0 }
        val holdSpeeds = speeds.filter { it.percent > 100 }
    }
}

object VideoPreferences {
    const val HOLD_RATE = "video_hold_percent"
    const val TOOLS = "video_toolbar"
    const val TRANSPORT = "player_bottom_bar"
    const val INLINE_TOOLS = "inline_video_toolbar"
}

/** A document-bound player. The media URL, credentials and decoder stay in the renderer. */
interface DocumentPlayer : AutoCloseable {
    enum class Operation { OPEN, STATUS, TOGGLE, PLAY, PAUSE, MUTE, UNMUTE, SPEED, BOOST, RELEASE, SEEK }
    fun command(operation: Operation, positionMs: Int = 0, complete: (DocumentFrame?) -> Unit)
}

data class DocumentFrame(val position: Int, val duration: Int, val paused: Boolean,
    val muted: Boolean, val speed: Float, val width: Int, val height: Int, val buffered: Int, val waiting: Boolean,
    val boosted: Boolean)
