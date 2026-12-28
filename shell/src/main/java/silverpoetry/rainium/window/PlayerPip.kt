package silverpoetry.rainium.window

import android.app.AppOpsManager
import android.app.PictureInPictureParams
import android.widget.Toast
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onLayoutRectChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntRect
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import androidx.lifecycle.Lifecycle

/** On Android 15+ the controls should disappear before the surface starts shrinking. */
interface PlayerTransitionHost {
    val windowPicture: WindowPicture
}

/** The platform keeps PiP parameters on the Activity, even after changing tabs. Keep the
 * last accepted parameters here so the next owner can retire stale auto-entry first. */
class WindowPicture(private val activity: ComponentActivity) {
    var applied: PictureInPictureParams? = null
        private set
    private var owner: Any? = null
    val presenting: Boolean get() = owner != null
    var entering by mutableStateOf(false)

    internal fun publish(player: Any, params: PictureInPictureParams) {
        if (owner !== player || applied != params) {
            activity.setPictureInPictureParams(params)
            applied = params
            owner = player
        }
    }

    internal fun release(player: Any) {
        if (owner !== player) return
        entering = false
        if (Build.VERSION.SDK_INT >= 31) {
            val off = PictureInPictureParams.Builder().setAutoEnterEnabled(false).build()
            activity.setPictureInPictureParams(off)
            applied = off
        } else applied = null
        owner = null
    }
}

internal class PictureInPicture(
    val active: Boolean = false,
    val enter: (() -> Unit)? = null,
    val viewport: Modifier = Modifier,
    val hideControls: Boolean = active,
)

internal fun pipFailure(mode: Int?) = when (mode) {
    AppOpsManager.MODE_IGNORED, AppOpsManager.MODE_ERRORED -> "请在系统设置中允许画中画"
    else -> "当前窗口暂时无法进入画中画"
}

private fun videoAspect(frame: Picture): Rational {
    val ratio = (frame.width.toFloat() / frame.height.coerceAtLeast(1)).coerceIn(.43f, 2.33f)
    return Rational((ratio * 1000).toInt(), 1000)
}

private data class Presentation(val picture: Picture, val rect: IntRect, val automatic: Boolean) {
    fun params(): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(videoAspect(picture))
            .setSourceRectHint(Rect(rect.left, rect.top, rect.right, rect.bottom))
        if (Build.VERSION.SDK_INT >= 31) {
            builder.setAutoEnterEnabled(automatic).setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }
}

/** Activity-wide PiP parameters belong to one visible regular player. Only the geometry
 * and the user's current playback choice cross the process boundary, never frame ticks. */
private class PlayerPip(private val activity: ComponentActivity, private val window: WindowPicture) {
    var active by mutableStateOf(activity.isInPictureInPictureMode)
        private set
    private var requested: Presentation? = null
    private var armed = false
    private var bounds = IntRect.Zero
    private var picture: Picture? = null
    private var automatic = false

    val viewport = Modifier.onLayoutRectChanged(throttleMillis = 80, debounceMillis = 80) {
        if (!active && !activity.isInPictureInPictureMode && it.boundsInWindow != bounds) {
            bounds = it.boundsInWindow
            publish()
        }
    }

    private val watch = Consumer<PictureInPictureModeChangedInfo> {
        active = it.isInPictureInPictureMode
        window.entering = false
    }
    private val leave = Runnable { if (automatic && !armed) enter() }

    fun attach() {
        activity.addOnPictureInPictureModeChangedListener(watch)
        activity.addOnUserLeaveHintListener(leave)
    }

    fun update(next: Picture?, auto: Boolean) {
        if (next == picture && automatic == auto) return
        picture = next
        automatic = auto
        publish()
    }

    private fun publish() {
        val frame = picture
        val rect = frame?.sourceRect(bounds)
        val next = if (frame != null && rect != null) Presentation(frame, rect, automatic) else null
        if (requested == next) return
        requested = next
        if (next == null) {
            disarm()
            return
        }
        val success = safely {
            window.publish(this, next.params())
            true
        }
        if (success) armed = Build.VERSION.SDK_INT >= 31 && next.automatic
        else disarm()
    }

    fun enter() {
        if (active || activity.isInPictureInPictureMode || activity.isFinishing || activity.isDestroyed) return
        val frame = picture ?: return
        val params = requested?.params() ?: PictureInPictureParams.Builder()
            .setAspectRatio(videoAspect(frame)).build()
        if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        if (safely { activity.enterPictureInPictureMode(params) }) return
        if (activity.isInPictureInPictureMode) return
        // A failed transition can also mean an unsupported window or a
        // system restriction. Only a confirmed app-op denial is a permission error.
        @Suppress("DEPRECATION")
        val mode = runCatching {
            activity.getSystemService(AppOpsManager::class.java)?.checkOpNoThrow(
                AppOpsManager.OPSTR_PICTURE_IN_PICTURE, android.os.Process.myUid(), activity.packageName)
        }.getOrNull()
        Toast.makeText(activity, pipFailure(mode), Toast.LENGTH_SHORT).show()
    }

    private inline fun safely(op: () -> Boolean): Boolean {
        if (activity.isFinishing || activity.isDestroyed) return false
        return try { op() }
        catch (_: IllegalStateException) { false }
        catch (_: IllegalArgumentException) { false }
        catch (_: SecurityException) { false }
        catch (_: UnsupportedOperationException) { false }
    }

    private fun disarm() {
        if (safely { window.release(this); true }) armed = false
    }

    fun release() {
        activity.removeOnPictureInPictureModeChangedListener(watch)
        activity.removeOnUserLeaveHintListener(leave)
        automatic = false
        requested = null
        picture = null
        disarm()
    }
}

@Composable
internal fun rememberPictureInPicture(allowed: Boolean, automatic: Boolean, picture: Picture?): PictureInPicture {
    val activity = LocalContext.current.playerActivity()
    if (activity == null || !allowed ||
        !remember(activity) { activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) }) {
        return PictureInPicture()
    }
    val host = activity as? PlayerTransitionHost
    val session = remember(activity) { PlayerPip(activity, host?.windowPicture ?: WindowPicture(activity)) }
    DisposableEffect(session) {
        session.attach()
        onDispose { session.release() }
    }
    SideEffect { session.update(picture, automatic && picture != null) }
    val entering = host?.windowPicture?.entering == true
    val manual = remember(session) { session::enter }
    return PictureInPicture(session.active, manual.takeIf { picture != null }, session.viewport,
        hideControls = session.active || entering)
}
