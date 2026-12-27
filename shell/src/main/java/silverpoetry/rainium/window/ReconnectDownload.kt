package silverpoetry.rainium.window

import silverpoetry.rainium.design.BrowserProgress
import android.app.Activity
import android.content.Intent
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import silverpoetry.rainium.design.BrowserDialog
import silverpoetry.rainium.downloads.AndroidDownloads
import silverpoetry.rainium.downloads.Transfer
import silverpoetry.rainium.downloads.fileLabel

/** Keep the document grant in the Downloads destination. Leaving the tab cancels an in-flight check. */
@Composable
internal fun ReconnectDownload(item: Transfer, manager: AndroidDownloads, close: () -> Unit, opened: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var problem by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (!selecting) return@rememberLauncherForActivityResult
        selecting = false
        val document = result.data?.data
        if (result.resultCode != Activity.RESULT_OK || document == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            try {
                val match = withContext(Dispatchers.IO) {
                    val job = currentCoroutineContext()
                    manager.linkPrevious(item, document) { job.ensureActive() }
                }
                if (match) opened() else problem = "名称或内容与原文件不一致，请重新选择"
            } catch (stop: CancellationException) {
                throw stop
            } catch (_: Exception) {
                problem = "无法读取或保留授权，请在系统下载目录选择原文件"
            } finally { busy = false }
        }
    }
    BrowserDialog(onDismissRequest = close, title = { Text("关联原文件") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(fileLabel(item.name), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(Formatter.formatFileSize(context, item.length) + "  ·  旧版下载")
            Text("在系统文件选择器中选中这份文件。核对内容后，Rainium 会保留只读权限，不复制或移动文件。")
            if (busy) BrowserProgress(Modifier.fillMaxWidth())
            problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = {
        Action(onClick = {
            problem = null
            selecting = true
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            }
            try { choose.launch(intent) }
            catch (_: RuntimeException) { selecting = false; problem = "无法启动系统文件选择器" }
        }, enabled = !busy && !selecting, prominent = true) { Text(if (busy) "正在核对" else "选择文件") }
    }, dismissButton = { Action(close) { Text("取消") } })
}
