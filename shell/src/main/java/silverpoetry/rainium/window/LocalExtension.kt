package silverpoetry.rainium.window

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*
import silverpoetry.rainium.browser.Crx3Package
import silverpoetry.rainium.platform.ExtensionFileHost
import java.io.File

/** The provider never receives a filesystem path. Verify the same private copy
 * that Chromium installs, even if the provider replaces the original. */
internal suspend fun installLocalExtension(context: Context, uri: Uri, expectedId: String?): String? {
    val host = context as? ExtensionFileHost ?: return "当前窗口不支持安装扩展"
    if (uri.scheme != "content") return "请用系统文件选择器打开 CRX 文件"
    val result = CompletableDeferred<String>()
    try {
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val display = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
            if (display != null && !display.endsWith(".crx", true)) {
                result.complete("请选择 .crx 格式的扩展文件")
                return@withContext
            }
            val file = File.createTempFile("local-", ".crx", context.cacheDir)
            var submitted = false
            try {
                checkNotNull(resolver.openInputStream(uri)).use { input ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(32 * 1024)
                        var count = 0
                        while (true) {
                            ensureActive()
                            val size = input.read(buffer)
                            if (size < 0) break
                            count += size
                            require(size > 0 && count <= Crx3Package.MAX_FILE)
                            output.write(buffer, 0, size)
                        }
                    }
                }
                val archive = File.createTempFile("check-", ".zip", context.cacheDir)
                val id = try {
                    file.inputStream().use { Crx3Package.extract(it, archive, expectedId) }
                } finally { archive.delete() }
                withContext(Dispatchers.Main.immediate) {
                    ensureActive()
                    submitted = host.installLocalPackage(id, file.absolutePath) { status ->
                        file.delete()
                        result.complete(status)
                    }
                    if (!submitted) result.complete("请在普通标签页中重试")
                }
            } finally { if (!submitted) file.delete() }
        }
        return when (val message = result.await()) {
            "", "cancel" -> null
            "changed" -> "安装环境已改变，请重新选择文件"
            "failed" -> "此扩展无法安装"
            else -> message.take(180)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: SecurityException) {
        return "无法读取文件，请重新选择"
    } catch (_: Exception) {
        return "无法验证扩展，请选择完整的 CRX3 文件（不超过 33 MB）"
    }
}

@Composable
internal fun LocalExtensionLink(manager: ExtensionManager) {
    val context = LocalContext.current
    if (context !is ExtensionFileHost) return
    var importing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !importing && manager.actions.regularPage) scope.launch {
            importing = true
            manager.error = null
            try {
                manager.error = installLocalExtension(context, uri, null)
                manager.revision++
            } finally { importing = false }
        }
    }
    val regular = manager.actions.regularPage
    SettingLink("从本地安装", when {
        !regular -> "请切换到普通标签页"
        importing -> "正在检查扩展…"
        else -> "选择 CRX 文件"
    }, R.drawable.ic_folder, enabled = regular && !importing && !manager.busy) {
        try {
            file.launch(arrayOf("*/*"))
        } catch (_: android.content.ActivityNotFoundException) {
            manager.error = "无法打开系统文件选择器"
        }
    }
}
