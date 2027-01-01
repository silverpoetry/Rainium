package silverpoetry.rainium.window

import silverpoetry.rainium.design.BrowserSheet
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import silverpoetry.rainium.design.DialogGroup
import silverpoetry.rainium.design.DialogLink
import silverpoetry.rainium.platform.DownloadFolders
import silverpoetry.rainium.platform.DownloadNotifications as Notices
import silverpoetry.rainium.platform.DownloadPromptHost
import silverpoetry.rainium.platform.DownloadTarget

@Composable
internal fun DownloadPreferences() {
    val context = LocalContext.current
    val folders = remember(context) { DownloadFolders(context) }
    var choose by remember { mutableStateOf(false) }
    var location by remember(context) { mutableStateOf(DownloadFolders.current(context)) }
    var target by remember(context) { mutableStateOf(DownloadTarget.preferred(context)) }
    DownloaderPreference(target) {
        it.save(context)
        target = it
    }
    if (target !is DownloadTarget.App) {
        SettingLink("默认下载位置", location.label, R.drawable.ic_folder) { choose = true }
    }
    if (choose) DownloadLocations(folders, location, { location = it }, { choose = false })
    val host = context as? DownloadPromptHost
    val external = target is DownloadTarget.App
    var ask by remember(host, target) { mutableStateOf(host?.askBeforeSaving(external)) }
    if (host != null && target != DownloadTarget.System) SettingsToggle("每次下载前询问",
        when {
            ask == null -> "由浏览器策略管理"
            target is DownloadTarget.App -> if (ask == true) "把下载链接发给第三方下载器前，先让你确认。"
                else "点击下载会直接把完整链接发给第三方下载器。链接可能包含临时凭证。"
            else -> "每次下载时选择文件名和保存位置"
        },
        ask == true, enabled = ask != null) {
        host.setAskBeforeSaving(it)
        ask = host.askBeforeSaving(external)
    }
    if (target == DownloadTarget.Rainium) {
        var confirmFileTypes by remember(folders) { mutableStateOf(folders.confirmFileTypes) }
        SettingsToggle("保存前确认文件来源", "下载安装包、脚本等文件后，需在下载页点「确认保存」", confirmFileTypes) {
            folders.confirmFileTypes = it
            confirmFileTypes = folders.confirmFileTypes
        }
    }
    DownloadNotificationStatus(preference = true)
}

@Composable
internal fun DownloadNotificationStatus(preference: Boolean = false, open: Boolean = false, showWarning: Boolean = true,
                                       onClose: () -> Unit = {}) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var revision by remember { mutableIntStateOf(0) }
    var show by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<Notices.Status?>(null) }
    var error by remember { mutableStateOf(false) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) revision++
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(revision, open, show) {
        status = withContext(Dispatchers.IO) {
            try { Notices.status(context) } catch (_: RuntimeException) { null }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { revision++ }
    val warning = status?.warning
    if (preference) {
        SettingLink("下载通知", warning ?: "下载进度、完成提醒与系统权限", R.drawable.ic_download) { show = true }
    } else if (showWarning && warning != null) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.NotificationsOff, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(warning, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { show = true }) { Text("通知设置") }
        }
    }
    if (!open && !show) return
    fun close() { show = false; error = false; onClose() }
    fun settings(channel: String? = null) { error = !context.openNotificationSettings(channel) }
    val ask = remember(context, revision) { Notices.shouldAsk(context) }
    BrowserSheet("下载通知", ::close, inset = 0.dp) {
        val channels = status?.takeIf { it.allowed == true }
        DialogGroup {
            if (ask) {
                DialogLink("允许发送通知", Icons.Outlined.Notifications) {
                    Notices.requested(context)
                    permission.launch(Notices.PERMISSION)
                }
            } else {
                DialogLink("系统通知设置", Icons.Outlined.Settings) { settings() }
            }
            channels?.progress?.let { active ->
                DialogLink("下载进度", Icons.Outlined.Download, summary = if (active) "已开启" else "已关闭") {
                    settings(Notices.PROGRESS)
                }
            }
            channels?.result?.let { active ->
                DialogLink("下载完成", Icons.Outlined.Done, summary = if (active) "已开启" else "已关闭") {
                    settings(Notices.RESULT)
                }
            }
        }
        val note = when {
            error -> "请在系统的应用信息中打开通知管理。"
            status?.allowed == false -> "应用通知已关闭，开启后可管理下载提醒。"
            channels?.progress == null && channels?.result == null -> "首次使用 Rainium 下载后，可单独设置进度和完成通知。"
            else -> "仅适用于 Rainium。其他下载器的通知由对应应用管理。"
        }
        Text(note, Modifier.padding(horizontal = 16.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyMedium,
            color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun Context.openNotificationSettings(channel: String?): Boolean {
    val app = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
    val specific = channel?.let {
        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName).putExtra(Settings.EXTRA_CHANNEL_ID, it)
    }
    val info = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
    for (intent in listOfNotNull(specific, app, info)) {
        try {
            startActivity(intent)
            return true
        } catch (_: android.content.ActivityNotFoundException) {
        } catch (_: SecurityException) { }
    }
    return false
}
