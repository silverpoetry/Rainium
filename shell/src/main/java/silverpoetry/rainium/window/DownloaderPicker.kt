package silverpoetry.rainium.window

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import silverpoetry.rainium.design.BrowserLazySheet
import silverpoetry.rainium.design.DialogChoice
import silverpoetry.rainium.design.DialogGroup
import silverpoetry.rainium.design.SheetSectionLabel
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
    val summary = if (target == DownloadTarget.System) "系统下载 · 每次确认" else downloaderLabel(target).text
    SettingLink("默认下载器", summary, R.drawable.ic_import) { choose = true }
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
    val title = if (defaults) "默认下载器" else "选择下载器"
    val groups = remember(entries) { entries?.groupBy { it.target.view } }
    val duplicates = remember(entries) { entries.orEmpty().groupingBy { it.name }.eachCount() }
    val direct = defaults && (context as? DownloadPromptHost)?.askBeforeSaving(external = true) == false
    BrowserLazySheet(title, dismiss, Modifier.selectableGroup()) { finish ->
        item("built-in") {
            DialogGroup {
                DialogChoice("Rainium", current == DownloadTarget.Rainium, "沿用网页登录状态") {
                    finish { select(DownloadTarget.Rainium) }
                }
                DialogChoice("系统下载", current == DownloadTarget.System, "由 Android 处理，每次下载前确认") {
                    finish { select(DownloadTarget.System) }
                }
            }
        }
        if (groups.isNullOrEmpty()) {
            item("status") { SheetSectionLabel(if (entries == null) "正在查找应用…" else "没有可接收下载链接的应用") }
        } else {
            for ((view, rows) in groups) {
                item("section-$view") {
                    SheetSectionLabel(if (view) "可打开下载链接的应用" else "可接收分享链接的应用")
                    if (defaults && view == groups.keys.first()) {
                        Text(if (direct) "第三方应用会直接收到完整下载链接，其中可能包含临时凭证。"
                            else "发送完整下载链接前会先询问。",
                            Modifier.padding(horizontal = 16.dp).padding(bottom = 10.dp),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                itemsIndexed(rows, key = { _, row -> row.target.component.flattenToString() }) { index, entry ->
                    // Keep the list lazy, with one continuous surface per section.
                    val top = if (index == 0) 18.dp else 0.dp
                    val bottom = if (index == rows.lastIndex) 18.dp else 0.dp
                    val colors = MaterialTheme.colorScheme
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(top, top, bottom, bottom))
                        .background(colors.surfaceContainerLowest)) {
                        val pkg = entry.target.component.packageName
                        DialogChoice(entry.name, entry.target == current,
                            summary = pkg.takeIf { (duplicates[entry.name] ?: 0) > 1 }) {
                            finish { select(entry.target) }
                        }
                    }
                }
            }
        }
    }
}
