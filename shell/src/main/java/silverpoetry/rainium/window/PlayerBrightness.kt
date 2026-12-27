package silverpoetry.rainium.window

import android.provider.Settings
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember

@Composable
internal fun rememberPlayerBrightness(window: Window?): PlayerBrightness? {
    val brightness = remember(window) { window?.let(::PlayerBrightness) }
    if (window != null) DisposableEffect(window) {
        val previous = window.volumeControlStream
        window.volumeControlStream = android.media.AudioManager.STREAM_MUSIC
        onDispose {
            window.volumeControlStream = previous
            brightness?.close()
        }
    }
    return brightness
}

/** Never writes system settings. Restore the exact override, including system-managed brightness. */
internal class PlayerBrightness(private val window: Window) : AutoCloseable {
    private val original = window.attributes.screenBrightness
    private var override: Float? = null
    private var closed = false

    fun current(): Float = window.attributes.screenBrightness

    fun startLevel(): Float {
        val value = current()
        if (value >= 0f) return value
        return try {
            Settings.System.getInt(window.context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
                .coerceIn(0, 255) / 255f
        } catch (_: SecurityException) { .5f }
    }

    fun apply(value: Float) {
        if (closed || current() == value) return
        window.attributes = window.attributes.apply { screenBrightness = value }
        override = value
    }

    override fun close() {
        if (current() == override) apply(original)
        closed = true
    }
}
