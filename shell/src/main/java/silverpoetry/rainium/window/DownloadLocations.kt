package silverpoetry.rainium.window

import android.content.ActivityNotFoundException
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import silverpoetry.rainium.browser.DownloadFolder
import silverpoetry.rainium.design.BrowserSheet
import silverpoetry.rainium.design.DialogGroup
import silverpoetry.rainium.design.DialogLink
import silverpoetry.rainium.platform.DownloadFolders

// The engine writes relative to the primary Download collection. No persistent tree grant.
private fun downloadFolder(uri: Uri): DownloadFolder? {
    if (uri.scheme != "content" || uri.authority != "com.android.externalstorage.documents" ||
        !DocumentsContract.isTreeUri(uri)) return null
    val path = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return null
    return when {
        path == "primary:Download" -> DownloadFolder.ROOT
        path.startsWith("primary:Download/") -> DownloadFolder.parse(path.removePrefix("primary:Download/"))
        else -> null
    }
}

/** The same system picker serves a single system task and the saved preference.
 * Only the preferences flow writes to disk. Cancelling leaves the caller's value intact. */
@Composable
internal fun rememberDownloadFolderPicker(current: DownloadFolder, onError: (String) -> Unit,
    select: (DownloadFolder) -> Unit): () -> Unit {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val folder = downloadFolder(uri)
        if (folder == null) onError("请选择本机 Download 下的文件夹，最多支持四层目录。")
        else select(folder)
    }
    return {
        try {
            picker.launch(DocumentsContract.buildDocumentUri(
                "com.android.externalstorage.documents", "primary:" + current.label))
        } catch (_: ActivityNotFoundException) {
            onError("未找到系统文件选择器。")
        } catch (_: SecurityException) {
            onError("系统不允许选择文件夹。")
        }
    }
}

@Composable
fun DownloadLocations(folders: DownloadFolders, current: DownloadFolder,
    onChange: (DownloadFolder) -> Unit, close: () -> Unit) {
    var error by remember { mutableStateOf<String?>(null) }
    var requested by remember { mutableStateOf<DownloadFolder?>(null) }
    var saved by remember { mutableStateOf<DownloadFolder?>(null) }
    val choose = rememberDownloadFolderPicker(current, { error = it }) { requested = it }
    LaunchedEffect(requested) {
        val folder = requested ?: return@LaunchedEffect
        try {
            if (current != folder) withContext(Dispatchers.IO) { folders.select(folder) }
            saved = folder
        } catch (_: IllegalStateException) {
            error = "无法保存下载位置，请稍后重试。"
        } catch (_: SecurityException) {
            error = "无法访问下载位置，请重新选择。"
        } finally {
            requested = null
        }
    }

    val enabled = requested == null
    BrowserSheet("默认下载位置", close, enabled = enabled, inset = 0.dp) { finish ->
        LaunchedEffect(saved) {
            saved?.let { folder -> finish { onChange(folder); close() } }
        }
        val colors = MaterialTheme.colorScheme
        val type = MaterialTheme.typography
        DialogGroup {
            DialogLink("选择文件夹", Icons.Outlined.FolderOpen, enabled, summary = current.label) {
                error = null
                choose()
            }
            if (current != DownloadFolder.ROOT) {
                Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button) {
                    requested = DownloadFolder.ROOT
                }.heightIn(min = 54.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Restore, null, Modifier.size(22.dp))
                    Text("恢复默认位置 Download", style = type.bodyLarge)
                }
            }
        }
        Text("可在本机 Download 下选择或新建文件夹。更改只影响新下载的文件。",
            Modifier.padding(horizontal = 16.dp, vertical = 10.dp), style = type.bodyMedium,
            color = colors.onSurfaceVariant)
        error?.let { Text(it, Modifier.padding(horizontal = 16.dp), color = colors.error) }
    }
}
