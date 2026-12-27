package silverpoetry.rainium.window

import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext

internal tailrec fun Context.playerActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.playerActivity()
    else -> null
}

/** A presentation on a secondary display has its own bounds and no Activity to rotate. */
val LocalPlayerOrientationRequest = staticCompositionLocalOf<((Boolean?) -> Unit)?> { null }

/** The page may also own an orientation request. Only release one still owned by this player. */
@Composable
internal fun PlayerOrientation(wide: Boolean?) {
    val request = LocalPlayerOrientationRequest.current
    if (request != null) {
        DisposableEffect(request, wide) {
            request(wide)
            onDispose { request(null) }
        }
        return
    }
    val activity = LocalContext.current.playerActivity() ?: return
    DisposableEffect(activity, wide) {
        val original = activity.requestedOrientation
        val desired = when (wide) {
            true -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            false -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            null -> original
        }
        val own = desired != original && !activity.isInMultiWindowMode && !activity.isInPictureInPictureMode &&
            runCatching { activity.requestedOrientation = desired }.isSuccess
        onDispose {
            if (own && !activity.isDestroyed && activity.requestedOrientation == desired) {
                runCatching { activity.requestedOrientation = original }
            }
        }
    }
}
