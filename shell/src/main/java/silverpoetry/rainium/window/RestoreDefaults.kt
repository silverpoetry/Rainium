package silverpoetry.rainium.window

import silverpoetry.rainium.design.PageFeedback
import silverpoetry.rainium.design.scrollSemantics
import androidx.compose.foundation.lazy.rememberLazyListState
import silverpoetry.rainium.design.BrowserButton
import silverpoetry.rainium.design.CheckboxSetting
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import silverpoetry.rainium.platform.DownloadPromptHost
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.design.BrowserDialog

private val ResetGroup.description get() = when (this) {
    ResetGroup.APPEARANCE -> "界面与标签页" to "恢复界面风格和布局，标签页从顶部按卡片排列，保留按钮顺序"
    ResetGroup.WEB -> "网页与浏览偏好" to "恢复网页显示、历史记录、输入建议和无痕显示偏好"
    ResetGroup.VIDEO -> "播放器与媒体" to "恢复网页视频工具、播放行为与长按倍率"
    ResetGroup.TOOLBAR -> "工具栏与菜单" to "恢复默认按钮和菜单，取消固定的扩展"
    ResetGroup.HOME -> "主页组件" to "恢复组件顺序、位置、间距和显示状态，保留网站和文件夹"
    ResetGroup.CLOCK -> "时钟" to "恢复时钟字体和大小"
    ResetGroup.WALLPAPER -> "壁纸" to "恢复普通和无痕主页的默认壁纸，保留相册原图"
    ResetGroup.SEARCH -> "搜索选项" to "恢复 Google 和默认顺序，关闭在线联想，保留自定义引擎"
    ResetGroup.DOWNLOAD -> "下载设置" to "恢复默认下载器、保存位置和确认选项，保留已下载的文件"
}

@Composable
internal fun RestoreDefaults(actions: BrowserActions, modifier: Modifier) {
    val reset = actions.transfer as? SettingsReset ?: return
    val promptHost = LocalContext.current as? DownloadPromptHost
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf(emptySet<ResetGroup>()) }
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val feedback = remember { PageFeedback() }
    var failure by remember { mutableStateOf<String?>(null) }
    val colors = MaterialTheme.colorScheme
    feedback.Host(modifier) { layer ->
        Column(layer.fillMaxSize().padding(bottom = 10.dp)) {
            val itemScroll = rememberLazyListState()
            LazyColumn(state = itemScroll,
                modifier = Modifier.scrollSemantics(itemScroll).weight(1f), contentPadding = PaddingValues(bottom = 18.dp)) {
                item {
                    Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("选择要恢复的设置", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        val all = selected.size == ResetGroup.entries.size
                        TextButton({ selected = if (all) emptySet() else ResetGroup.entries.toSet() }, enabled = !busy) {
                            Text(if (all) "取消全选" else "全选")
                        }
                    }
                    Text("书签、历史、登录状态、扩展和下载文件都会保留。网站权限和应用跳转需单独管理。",
                        Modifier.padding(start = 8.dp, end = 8.dp, bottom = 16.dp), color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium)
                }
                item {
                    SettingsGroup("本机设置") {
                        for (group in ResetGroup.entries) {
                            val (title, detail) = group.description
                            CheckboxSetting(title, detail, group in selected, enabled = !busy) {
                                selected = if (it) selected + group else selected - group
                                failure = null
                            }
                        }
                    }
                }
            }
            failure?.let { Text(it, Modifier.padding(8.dp), color = colors.onSurfaceVariant) }
            BrowserButton({ confirm = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy && selected.isNotEmpty()) {
                Text(if (busy) "正在恢复" else if (selected.isEmpty()) "恢复所选设置" else "恢复所选设置（" + selected.size + "）")
            }
        }
    }
    if (confirm) BrowserDialog(onDismissRequest = { confirm = false },
        title = { Text("恢复选中的设置？") },
        text = { Text(selected.joinToString("、") { it.description.first } + "将恢复默认值。" +
            if (ResetGroup.WALLPAPER in selected) "当前壁纸副本会被移除。" else "") },
        dismissButton = { Action({ confirm = false }) { Text("取消") } },
        confirmButton = { Action({
            confirm = false
            val requested = selected
            busy = true
            scope.launch {
                // A confirmed change must be published even if the user goes back during IO.
                withContext(NonCancellable) {
                    val failed = withContext(Dispatchers.IO) {
                        requested.filterTo(linkedSetOf()) { group ->
                            try {
                                reset.reset(group)
                                false
                            } catch (_: java.io.IOException) { true }
                              catch (_: IllegalStateException) { true }
                              catch (_: SecurityException) { true }
                        }
                    }
                    // Chromium profile preferences are UI-thread bound.
                    if (ResetGroup.DOWNLOAD in requested && ResetGroup.DOWNLOAD !in failed) {
                        promptHost?.resetDownloadPrompt()
                    }
                    if (ResetGroup.WEB in requested && ResetGroup.WEB !in failed && !actions.adjustDefaultZoom(100)) {
                        failed.add(ResetGroup.WEB)
                    }
                    val touched = requested.mapNotNullTo(linkedSetOf()) { it.updates }
                    if (touched.isNotEmpty()) actions.refreshSettings(touched)
                    selected = failed
                    if (failed.isEmpty()) feedback.show("已恢复所选设置")
                    failure = if (failed.isEmpty()) null else
                        "以下设置未能确认，请检查后再试。" + failed.joinToString("、") { it.description.first }
                    busy = false
                }
            }
        }, destructive = true) { Text("确认恢复") } })
}
