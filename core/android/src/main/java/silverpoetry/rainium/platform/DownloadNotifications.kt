package silverpoetry.rainium.platform

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/** Read the real channels. Chromium owns foreground work and both channel definitions. */
object DownloadNotifications {
    const val PROGRESS = "downloads"
    const val RESULT = "completed_downloads"
    const val PERMISSION = Manifest.permission.POST_NOTIFICATIONS

    fun needsPermission(context: Context) = Build.VERSION.SDK_INT >= 33 &&
        context.checkSelfPermission(PERMISSION) != PackageManager.PERMISSION_GRANTED

    private fun state(context: Context) = context.getSharedPreferences("download-notice-ui", Context.MODE_PRIVATE)

    fun requested(context: Context) {
        state(context).edit().putBoolean("asked", true).apply()
    }

    /** Do not interrupt a restored transfer, background work or private browsing. */
    fun shouldAsk(context: Context) = needsPermission(context) && !state(context).getBoolean("asked", false)

    data class Status(val allowed: Boolean, val progress: Boolean?, val result: Boolean?) {
        val warning get() = when {
            !allowed -> "Rainium 通知已关闭"
            progress == false && result == false -> "下载通知已关闭"
            progress == false -> "下载进度通知已关闭"
            result == false -> "下载完成通知已关闭"
            else -> null
        }
    }

    fun status(context: Context): Status {
        val manager = context.getSystemService(NotificationManager::class.java)
        fun enabled(id: String): Boolean? {
            val channel = manager.getNotificationChannel(id) ?: return null
            return channel.importance != NotificationManager.IMPORTANCE_NONE &&
                !(Build.VERSION.SDK_INT >= 28 && channel.group?.let { manager.getNotificationChannelGroup(it)?.isBlocked } == true)
        }
        return Status(manager.areNotificationsEnabled(), enabled(PROGRESS), enabled(RESULT))
    }
}

/** Backed directly by the active Chromium profile. Null means managed or unavailable. */
interface DownloadPromptHost {
    fun askBeforeSaving(external: Boolean): Boolean?
    fun setAskBeforeSaving(value: Boolean)
    fun resetDownloadPrompt()
}
