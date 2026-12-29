package silverpoetry.rainium.window

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import silverpoetry.rainium.browser.BrowserPrompt
import silverpoetry.rainium.browser.RainiumRelease

/** Keep diagnostics in the calling window. Opening it must not navigate the active tab. */
@Composable
internal fun AboutRainium(chromiumVersion: String, dismiss: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val exit = produceState<String?>(null, context) {
        if (Build.VERSION.SDK_INT >= 30) value = withContext(Dispatchers.IO) {
            val manager = context.getSystemService(ActivityManager::class.java)
            val item = try {
                manager?.getHistoricalProcessExitReasons(null, 0, 16)
                    ?.firstOrNull { it.processName == context.packageName }
            } catch (_: RuntimeException) { null } ?: return@withContext null
            val reason = when (item.reason) {
                ApplicationExitInfo.REASON_CRASH -> "应用异常"
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "原生进程异常"
                ApplicationExitInfo.REASON_ANR -> "应用无响应"
                ApplicationExitInfo.REASON_LOW_MEMORY -> "系统内存不足"
                ApplicationExitInfo.REASON_USER_REQUESTED -> "用户结束运行"
                else -> "系统记录 " + item.reason
            }
            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                .format(Date(item.timestamp)) + "  ·  " + reason
        }
    }.value
    val request = remember(chromiumVersion, exit) {
        val details = listOfNotNull("Rainium", RainiumRelease.DISPLAY,
            "Chromium " + chromiumVersion + "\nAndroid " + Build.VERSION.RELEASE + "  ·  " + Build.MODEL, exit)
        BrowserPrompt("关于与诊断", details, "完成", "", null, false) { _, _ -> }.asDiagnostics()
    }
    EnginePrompt(request, dismiss = dismiss)
}
