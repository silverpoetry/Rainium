package silverpoetry.rainium.window

import android.app.Activity
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun Context.openDefaultApps() {
    for (action in listOf(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, Settings.ACTION_SETTINGS)) {
        try {
            startActivity(Intent(action))
            return
        } catch (_: ActivityNotFoundException) {
            // Some system images omit the dedicated defaults screen.
        } catch (_: SecurityException) {
            // A vendor can expose a system-only Settings activity.
        }
    }
    Toast.makeText(this, "请在系统设置的「默认应用」中选择浏览器", Toast.LENGTH_LONG).show()
}

@Composable
internal fun DefaultBrowserPreference(guide: Boolean = false) {
    val context = LocalContext.current
    if (Build.VERSION.SDK_INT < 29) {
        SettingLink(if (guide) "将 Rainium 设为默认浏览器" else "默认浏览器", "前往系统设置", R.drawable.ic_page) { context.openDefaultApps() }
        return
    }

    val role = RoleManager.ROLE_BROWSER
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var held by remember { mutableStateOf(false) }
    var pending by rememberSaveable { mutableStateOf(false) }
    var useSettings by rememberSaveable { mutableStateOf(false) }
    // RequestRoleActivity identifies the caller from the result channel.
    // A plain startActivity leaves getCallingPackage() null and immediately closes.
    val request = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        pending = false
        // Disallow a second automatic prompt after a denial. The user can opt in
        // to opening system settings with another tap.
        useSettings = it.resultCode != Activity.RESULT_OK
    }

    LaunchedEffect(lifecycle, context, pending) {
        if (pending) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            held = withContext(Dispatchers.IO) {
                try {
                    context.getSystemService(RoleManager::class.java)?.isRoleHeld(role) == true
                } catch (_: SecurityException) { false }
            }
            if (held) useSettings = false
        }
    }
    val summary = when {
        held -> "已设为默认浏览器"
        useSettings -> "未更改，点此打开系统默认应用设置"
        else -> "在系统中设置"
    }
    val title = if (!guide) "默认浏览器" else if (held) "Rainium 已是默认浏览器" else "将 Rainium 设为默认浏览器"
    SettingLink(title, if (guide && !useSettings) "" else summary, R.drawable.ic_page, enabled = !pending) {
        if (pending) return@SettingLink
        if (!useSettings && !held) {
            try {
                val roles = context.getSystemService(RoleManager::class.java)
                if (roles != null && roles.isRoleAvailable(role) && !roles.isRoleHeld(role)) {
                    pending = true
                    request.launch(roles.createRequestRoleIntent(role))
                    return@SettingLink
                }
            } catch (_: ActivityNotFoundException) {
                pending = false
            } catch (_: SecurityException) {
                pending = false
            }
        }
        context.openDefaultApps()
    }
}
