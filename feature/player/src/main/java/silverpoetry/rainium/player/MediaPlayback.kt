package silverpoetry.rainium.player

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Surface
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.hls.HlsDataSourceFactory
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import silverpoetry.rainium.browser.DirectMedia
import silverpoetry.rainium.browser.VideoHandoff

/** Pause the web element only after a seekable video track is buffered. */
@UnstableApi
internal class MediaPlayback(
    private val context: Context,
    private val lease: VideoHandoff,
    private val render: (PlayerFrame) -> Unit,
    private val finished: (Boolean) -> Unit,
) : PlaybackControls, Player.Listener {
    private val main = Handler(Looper.getMainLooper())
    private var player: ExoPlayer? = null
    private val rate = PlaybackRate()
    private val volume = SessionVolume.create(context)
    private val deviceAudio = SessionVolume.deviceAudio(context.packageName)
    private var allowed = true
    private var taking = false
    private var ready = false
    private var closed = false
    private val timeout = Runnable { finish(true) }
    private val tick = Runnable { player?.let(::publish) }

    fun start(media: DirectMedia, surface: Surface?) {
        main.postDelayed(timeout, 15000)
        try {
            val item = MediaItem.fromUri(Uri.parse(media.uri.toASCIIString()))
            // The minimum retry count controls error propagation, not actual retries.
            val errors = object : DefaultLoadErrorHandlingPolicy(0) {
                override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo) = C.TIME_UNSET
            }
            val source = if (media.hls) {
                val transport = HlsDataSourceFactory { type -> HlsSource(media, type == C.DATA_TYPE_MANIFEST) }
                HlsMediaSource.Factory(transport).setLoadErrorHandlingPolicy(errors).createMediaSource(item)
            } else {
                ProgressiveMediaSource.Factory { RangeSource(media) }
                    .setLoadErrorHandlingPolicy(errors).createMediaSource(item)
            }
            val decoder = ExoPlayer.Builder(context).build()
            player = decoder
            if (deviceAudio) {
                decoder.setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, true)
                decoder.setHandleAudioBecomingNoisy(true)
                decoder.setWakeMode(C.WAKE_MODE_LOCAL)
            }
            decoder.volume = 0f
            decoder.setVideoSurface(surface)
            decoder.addListener(this)
            decoder.setMediaSource(source)
            decoder.prepare()
        } catch (_: RuntimeException) { finish(true) }
    }

    override fun onPlayerError(error: PlaybackException) {
        main.post { finish(true) }
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (closed) return
        if (!taking && player.playbackState == Player.STATE_READY && player.videoSize.width > 0) {
            if (player.duration !in 1..Int.MAX_VALUE.toLong() || player.isCurrentMediaItemLive ||
                !player.isCurrentMediaItemSeekable) return finish(true)
            taking = true
            lease.take { point ->
                if (closed) return@take
                if (point == null) return@take finish(true)
                player.seekTo(point.positionMs.toLong().coerceIn(0, player.duration - 1))
                volume.initialize(point.volume <= 0f)
                applyMute(player)
                rate.select(point.speed)
                player.setPlaybackSpeed(rate.current)
                player.playWhenReady = allowed && !point.paused
                ready = true
                main.removeCallbacks(timeout)
                publish(player)
            }
        }
        if (ready) publish(player)
    }

    private fun publish(player: Player) {
        if (!ready || closed) return
        val size = player.videoSize
        if (size.width <= 0 || size.height <= 0 || player.duration !in 1..Int.MAX_VALUE.toLong()) return
        val paused = !player.playWhenReady || player.playbackState == Player.STATE_ENDED
        if (paused && rate.boosted) boost(false)
        render(PlayerFrame(size.width, size.height, player.duration.toInt(), player.currentPosition.toInt(),
            paused, volume.level, player.playbackParameters.speed, rate.boosted, player.bufferedPosition.coerceIn(0L, player.duration).toInt(),
            !paused && !player.isPlaying, volume.silent))
        main.removeCallbacks(tick)
        if (!paused) main.postDelayed(tick, 500)
    }

    override fun output(surface: Surface?) {
        player?.setVideoSurface(surface)
    }

    override fun speed(percent: Int) {
        val p = player ?: return
        rate.select(percent.coerceIn(75, 300) / 100f)
        p.setPlaybackSpeed(rate.current)
    }

    override fun boost(pressed: Boolean, percent: Int) {
        val p = player ?: return
        rate.boost(pressed, !p.playWhenReady || p.playbackState == Player.STATE_ENDED, percent / 100f)
        p.setPlaybackSpeed(rate.current)
    }

    override fun seek(position: Int) {
        if (rate.boosted) boost(false)
        val p = player ?: return
        if (ready) p.seekTo(position.toLong().coerceIn(0, p.duration - 1))
    }

    override fun toggle() = updatePlaying(null)
    override fun setPlaying(playing: Boolean) = updatePlaying(playing)

    private fun updatePlaying(playing: Boolean?) {
        val p = player ?: return
        if (!allowed || !ready || playing == (p.playWhenReady && p.playbackState != Player.STATE_ENDED)) return
        if (rate.boosted) boost(false)
        if (p.playbackState == Player.STATE_ENDED) {
            p.seekTo(0)
            p.play()
        } else p.playWhenReady = !p.playWhenReady
    }

    override fun allowPlayback(allowed: Boolean) {
        this.allowed = allowed
        if (!allowed) player?.pause()
    }

    private fun applyMute(player: Player) {
        player.volume = if (deviceAudio) volume.gain else 0f
    }

    override fun mute() {
        val p = player ?: return
        volume.toggle()
        applyMute(p)
        publish(p)
    }

    override fun onDeviceVolumeChanged(volume: Int, muted: Boolean) {
        this.volume.refresh()
        player?.let(::publish)
    }

    override fun beginVolume(): Float? = volume.begin()

    override fun volume(level: Float?, commit: Boolean): Float? {
        val p = player ?: return null
        val before = volume.gain
        val result = volume.change(level, commit)
        if (before != volume.gain) applyMute(p)
        publish(p)
        return result
    }

    private fun finish(failed: Boolean) {
        if (closed) return
        closed = true
        main.removeCallbacksAndMessages(null)
        val p = player
        player = null
        val position = if (ready && !failed) p?.currentPosition?.toInt() else null
        val paused = p == null || !p.playWhenReady || p.playbackState == Player.STATE_ENDED
        p?.removeListener(this)
        p?.release()
        lease.release(position, paused)
        finished(failed)
    }

    override fun close() = finish(false)
}
