package silverpoetry.rainium.window

import android.app.NotificationManager
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsOff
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
import silverpoetry.rainium.platform.DownloadPermissionHost
import silverpoetry.rainium.platform.TransferNotices

@Composable
internal fun DownloadNotificationStatus() {
    val context = LocalContext.current
    val host = context as? DownloadPermissionHost ?: return
    if (context.applicationContext !is TransferNotices) return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var revision by remember { mutableIntStateOf(0) }
    var hint by remember { mutableStateOf<String?>(null) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) revision++
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(revision) {
        hint = withContext(Dispatchers.IO) {
            val manager = context.getSystemService(NotificationManager::class.java)
            try {
                fun blocked(id: String) = manager.getNotificationChannel(id)?.importance == NotificationManager.IMPORTANCE_NONE
                when {
                    !manager.areNotificationsEnabled() -> "下载通知已关闭"
                    blocked(TransferNotices.LIVE) && blocked(TransferNotices.RESULT) -> "下载通知已关闭"
                    blocked(TransferNotices.LIVE) -> "进度通知已关闭"
                    blocked(TransferNotices.RESULT) -> "结果通知已关闭"
                    else -> null
                }
            } catch (_: RuntimeException) { null }
        }
    }
    val description = hint ?: return
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.NotificationsOff, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(description, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = host::manageDownloadPermission) { Text("通知设置") }
    }
}
