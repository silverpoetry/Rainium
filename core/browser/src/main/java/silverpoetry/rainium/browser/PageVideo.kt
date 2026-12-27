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

enum class VideoAction { PAUSE, PLAY, REWIND, FORWARD, NORMAL, FAST, DOUBLE, DISMISS }

/** A document-bound player. The media URL, credentials and decoder stay in the renderer. */
interface DocumentPlayer : AutoCloseable {
    enum class Operation { OPEN, STATUS, TOGGLE, PLAY, PAUSE, MUTE, UNMUTE, SPEED, BOOST, RELEASE, SEEK, FIT, CROP, ORIGINAL }
    fun command(operation: Operation, positionMs: Int = 0, complete: (DocumentFrame?) -> Unit)
}

data class DocumentFrame(val position: Int, val duration: Int, val paused: Boolean,
    val muted: Boolean, val speed: Float, val width: Int, val height: Int, val buffered: Int, val waiting: Boolean,
    val boosted: Boolean)
