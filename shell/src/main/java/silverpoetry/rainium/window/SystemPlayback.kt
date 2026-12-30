package silverpoetry.rainium.window

import android.app.PendingIntent
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import silverpoetry.rainium.player.PlayerControls
import silverpoetry.rainium.player.PlayerFrame

/** Retiring one player cannot clear the controller already attached by its successor. */
internal class WindowMedia(private val change: (MediaController?) -> Unit) {
    private var owner: MediaController? = null
    fun attach(next: MediaController) {
        owner = next
        change(next)
    }
    fun detach(closing: MediaController) {
        if (owner !== closing) return
        owner = null
        change(null)
    }
}

/** Only regular tabs publish a media session. Metadata and playback state have separate lifetimes. */
@Composable
internal fun SystemPlayback(player: PlayerControls, frames: State<PlayerFrame?>, card: MediaCard, bind: WindowMedia) {
    val activity = LocalActivity.current ?: return
    val context = LocalContext.current.applicationContext
    val current by frames
    val info by rememberUpdatedState(card)
    LaunchedEffect(player, activity, context, bind) {
        val session = try {
            MediaSession(context, "Video")
        } catch (_: RuntimeException) {
            // System session limits should never prevent local playback.
            return@LaunchedEffect
        }
        val controller = session.controller
        try {
            // The system can open the media card without ever opening the notification.
            // Reuse the player window without putting its URL or metadata into an intent.
            val resume = Intent(context, activity.javaClass)
                .setAction(Intent.ACTION_MAIN)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP)
            session.setSessionActivity(PendingIntent.getActivity(context, 0, resume,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            session.setCallback(object : MediaSession.Callback() {
                override fun onPlay() = player.setPlaying(true)
                override fun onStop() = player.close()
                override fun onPause() = player.setPlaying(false)
                override fun onSeekTo(pos: Long) {
                    val duration = current?.duration ?: return
                    if (duration > 0) player.seek(pos.coerceIn(0L, duration - 1L).toInt())
                }
                override fun onFastForward() { current?.let { onSeekTo(it.position + 10_000L) } }
                override fun onRewind() { current?.let { onSeekTo(it.position - 10_000L) } }
            })
            var duration = 0
            var shown: MediaCard? = null
            snapshotFlow { current?.let { it to info } }.collect { update ->
                val (value, details) = update ?: return@collect
                if (duration != value.duration || shown != details) {
                    shown = details
                    duration = value.duration
                    session.setMetadata(MediaMetadata.Builder()
                        .putString(MediaMetadata.METADATA_KEY_TITLE, details.title)
                        .apply {
                            details.site?.let { putString(MediaMetadata.METADATA_KEY_ARTIST, it) }
                            details.cover?.let { putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, it) }
                        }
                        .putLong(MediaMetadata.METADATA_KEY_DURATION, duration.toLong()).build())
                }
                val transport = PlaybackState.ACTION_STOP or PlaybackState.ACTION_PLAY or
                    PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE
                val seek = PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_FAST_FORWARD or PlaybackState.ACTION_REWIND
                session.setPlaybackState(PlaybackState.Builder()
                    .setActions(if (value.duration > 0) transport or seek else transport)
                    .setBufferedPosition(value.buffered.toLong())
                    .setState(when {
                        value.paused -> PlaybackState.STATE_PAUSED
                        value.waiting -> PlaybackState.STATE_BUFFERING
                        else -> PlaybackState.STATE_PLAYING
                    }, value.position.toLong(), if (value.paused || value.waiting) 0f else value.speed).build())
                if (!session.isActive) {
                    session.isActive = true
                    bind.attach(controller)
                }
            }
        } finally {
            session.setSessionActivity(null)
            session.setCallback(null)
            session.release()
            bind.detach(controller)
        }
    }
}
