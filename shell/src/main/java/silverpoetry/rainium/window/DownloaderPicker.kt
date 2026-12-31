package silverpoetry.rainium.window

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import silverpoetry.rainium.design.LocalPanelHeaderPadding
import silverpoetry.rainium.design.DialogChoice
import silverpoetry.rainium.design.DialogGroup
import silverpoetry.rainium.platform.DownloadTarget
import silverpoetry.rainium.platform.DownloadPromptHost

internal data class DownloaderLabel(val text: String, val missing: Boolean = false, val loading: Boolean = false)

@Composable
internal fun downloaderLabel(target: DownloadTarget): DownloaderLabel {
    if (target !is DownloadTarget.App) return DownloaderLabel(if (target == DownloadTarget.System) "系统下载" else "Rainium")
    val context = LocalContext.current
    return key(target) {
        produceState(DownloaderLabel("正在检查应用…", loading = true), context) {
            val name = withContext(Dispatchers.IO) { target.displayName(context) }
            value = if (name == null) DownloaderLabel("应用不可用", missing = true) else DownloaderLabel(name)
        }.value
    }
}

@Composable
internal fun DownloaderPreference(target: DownloadTarget, onChange: (DownloadTarget) -> Unit) {
    var choose by remember { mutableStateOf(false) }
    SettingLink("默认下载器", downloaderLabel(target).text, R.drawable.ic_import) { choose = true }
    if (choose) DownloaderPicker(target, true, { choose = false }) {
        onChange(it)
        choose = false
    }
}

@Composable
internal fun DownloaderPicker(
    current: DownloadTarget, defaults: Boolean, dismiss: () -> Unit, select: (DownloadTarget) -> Unit,
) {
    val context = LocalContext.current
    val entries by produceState<List<DownloadTarget.Choice>?>(null, context) {
        value = withContext(Dispatchers.IO) {
            try { DownloadTarget.choices(context) } catch (_: SecurityException) { emptyList() }
        }
    }
    var selection by remember { mutableStateOf<DownloadTarget?>(null) }
    val title = if (defaults) "默认下载器" else "选择下载器"
    AdaptivePanel(title, dismiss = { selection?.let(select) ?: dismiss() }, handleHeader = true) {
        val close = LocalPanelClose.current ?: dismiss
        fun choose(target: DownloadTarget) {
            if (selection != null) return
            selection = target
            close()
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 490.dp).selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = LocalPanelHeaderPadding.current)) {
            if (defaults) item {
                val direct = (context as? DownloadPromptHost)?.askBeforeSaving(external = true) == false
                Text(if (direct) "选择第三方下载器后，点击下载会直接把完整链接交给它。"
                    else "选择第三方下载器后，每次发送下载链接前会请你确认。",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item {
                DialogGroup {
                    DialogChoice("Rainium", current == DownloadTarget.Rainium, "沿用网页登录状态") {
                        choose(DownloadTarget.Rainium)
                    }
                    DialogChoice("系统下载", current == DownloadTarget.System, "交给 Android 下载服务") {
                        choose(DownloadTarget.System)
                    }
                }
            }
            val choices = entries
            if (choices.isNullOrEmpty()) item {
                Text(if (choices == null) "正在查找应用…" else "没有可接收下载链接的应用",
                    Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
            } else for ((view, rows) in choices.groupBy { it.target.view }) {
                item {
                    Text(if (view) "支持下载链接" else "可接收分享链接的应用",
                        Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                }
                items(rows, key = { view.toString() + it.target.component.flattenToString() }) { entry ->
                    DialogGroup {
                        DialogChoice(entry.name, entry.target == current, entry.target.component.packageName) {
                            choose(entry.target)
                        }
                    }
                }
            }
        }
    }
}
