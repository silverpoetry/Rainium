package silverpoetry.rainium.window

import silverpoetry.rainium.design.BrowserSheet
import silverpoetry.rainium.design.BrowserLazySheet
import silverpoetry.rainium.design.PreferenceSlider
import silverpoetry.rainium.design.BrowserListItem
import silverpoetry.rainium.design.BrowserProgress
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.*

@Composable
internal fun PageTools(command: BrowserCommand, browser: BrowserWindow, onChoose: (PageVideo) -> Unit,
    dismiss: () -> Unit) {
    if (command == BrowserCommand.TEXT_SIZE) {
        BrowserSheet(command.label, dismiss, inset = 0.dp) {
            var percent by remember(browser) { mutableIntStateOf(100) }
            var available by remember(browser) { mutableStateOf<Boolean?>(null) }
            fun scale(value: Int) {
                val bounded = value.coerceIn(PageReading.MIN_ZOOM, PageReading.MAX_ZOOM)
                available = browser.setPageZoom(bounded)
                if (available == true) percent = bounded
            }
            LaunchedEffect(browser) {
                val initial = browser.pageZoom()
                available = initial != null
                if (initial != null) percent = initial
            }
            if (available != true) {
                if (available == false) Text("当前网页无法缩放", Modifier.padding(12.dp))
                else BrowserProgress(Modifier.fillMaxWidth())
                return@BrowserSheet
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ scale(percent - 10) }, enabled = percent > 60) { Icon(Icons.Outlined.Remove, "缩小") }
                PreferenceSlider(percent.toFloat(), { percent = it.toInt() }, modifier = Modifier.weight(1f),
                    range = 60f..220f, steps = 15, onValueChangeFinished = { scale(percent) })
                IconButton({ scale(percent + 10) }, enabled = percent < 220) { Icon(Icons.Outlined.Add, "放大") }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("此网站  $percent%", Modifier.weight(1f))
                TextButton({ scale(100) }, enabled = percent != 100) { Text("恢复默认") }
            }
        }
        return
    }
    var choices by remember { mutableStateOf<List<VideoChoice>?>(null) }
    var note by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<VideoChoice?>(null) }
    var alive by remember { mutableStateOf(true) }
    DisposableEffect(Unit) { onDispose { alive = false } }
    var revision by remember { mutableIntStateOf(0) }
    LaunchedEffect(revision) {
        val request = revision
        browser.listVideos { if (alive && request == revision) choices = it }
    }
    BrowserLazySheet(command.label, dismiss) { finish ->
        if (choices == null || pending != null) item { BrowserProgress(Modifier.fillMaxWidth()) }
        if (choices?.isEmpty() == true) item { Text("没有可识别的视频。请在网页中播放后再试。", Modifier.padding(22.dp)) }
        if (note.isNotEmpty()) item { Text(note, Modifier.padding(16.dp)) }
        items(choices.orEmpty(), key = { it.key }) { choice ->
            val duration = choice.seconds?.let { "%d:%02d".format(it / 60, it % 60) }
            val index = if (choices.orEmpty().size > 1) "第 " + (choice.index + 1) + " 个" else null
            BrowserListItem(headlineContent = { Text(choice.title.ifBlank { "视频" }, maxLines = 2,
                overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text(listOfNotNull(index, duration, if (choice.playing) "正在播放" else "未播放").joinToString(" · ")) },
                leadingContent = { Icon(Icons.Outlined.PlayCircle, null) },
                modifier = Modifier.clickable(enabled = pending == null) {
                    if (pending != null) return@clickable
                    pending = choice
                    browser.chooseVideo(choice) { video ->
                        if (alive && pending == choice) {
                            if (video != null) finish { onChoose(video) }
                            else {
                                pending = null
                                note = "页面已变化，请重新选择"
                                choices = null
                                revision++
                            }
                        }
                    }
                },
                containerColor = androidx.compose.ui.graphics.Color.Transparent)
        }
    }
}
