package silverpoetry.rainium.player

import android.app.Activity
import android.app.Instrumentation
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock

/** Exercise real Android steps only on an idle emulator and only when explicitly selected. */
class VolumeCheck : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        if (arguments?.getString("require") == "MEDIA_STEPS" && Build.HARDWARE.startsWith("ranchu")) start()
        else finish(Activity.RESULT_CANCELED, Bundle())
    }

    override fun onStart() {
        val audio = targetContext.getSystemService(AudioManager::class.java)
        val stream = AndroidMediaStream(audio)
        val initial = stream.index
        val limits = stream.range
        check(!audio.isMusicActive && initial in limits && limits.last - limits.first > 2)
        val target = if (initial > limits.first + 1) initial - 1 else initial + 1
        val level = SessionVolume(stream)
        val fraction = (target - limits.first).toFloat() / (limits.last - limits.first)
        try {
            level.initialize(false)
            check(level.begin() != null)
            check(level.change(fraction, false) == fraction)
            SystemClock.sleep(120)
            check(audio.getStreamVolume(AudioManager.STREAM_MUSIC) == target && level.gain == 1f)
            level.change(null, false)
            check(stream.index == initial)
            level.begin()
            check(level.change(fraction, true) == fraction && stream.index == target)
            level.toggle()
            check(stream.index == target && level.gain == 0f)
        } finally {
            if (stream.index == target) stream.index = initial
        }
        check(stream.index == initial)
        finish(Activity.RESULT_OK, Bundle().apply { putString("volume", "stream-music,step,cancel,commit,mute,restore") })
    }
}
