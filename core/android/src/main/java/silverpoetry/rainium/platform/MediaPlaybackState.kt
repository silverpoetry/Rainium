package silverpoetry.rainium.platform

import android.graphics.Bitmap

/** Native playback feeds the same tab media controller as web playback. */
data class MediaPlaybackState(
    val controls: MediaTransport, val title: String, val site: String?, val cover: Bitmap?,
    val position: Int, val duration: Int, val speed: Float, val paused: Boolean,
)

interface MediaTransport {
    fun playing(value: Boolean)
    fun seek(positionMs: Long)
    fun skip(deltaMs: Int)
    fun stop()
}
