package silverpoetry.rainium.window

import silverpoetry.rainium.design.FeedbackSurface
import silverpoetry.rainium.design.scrollSemantics
import androidx.compose.foundation.lazy.rememberLazyListState
import silverpoetry.rainium.design.PreferenceSlider
import silverpoetry.rainium.design.BrowserListItem
import silverpoetry.rainium.design.BrowserProgress
import silverpoetry.rainium.design.BrowserSearchField
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import silverpoetry.rainium.browser.*

@Composable
internal fun PageTools(command: BrowserCommand, browser: BrowserWindow, onChoose: (PageVideo) -> Unit,
    dismiss: () -> Unit) {
    BackHandler(onBack = dismiss)
    if (command == BrowserCommand.FIND) {
        var query by remember(browser) { mutableStateOf("") }
        var submitted by remember(browser) { mutableStateOf("") }
        var progress by remember(browser) { mutableStateOf<FindProgress?>(null) }
        var error by remember(browser) { mutableStateOf(false) }
        val focus = remember { FocusRequester() }
        val message = when {
            error -> "无法查找"
            progress?.complete != true -> ""
            progress?.total == 0 -> "无结果"
            else -> "${progress?.current}/${progress?.total}"
        }
        fun search(forward: Boolean) {
            if (!PageReading.accepts(query)) return
            val request = query
            submitted = request
            error = !browser.findOnPage(request, forward) {
                if (query == request) progress = it
            }
        }
        DisposableEffect(browser) { onDispose { browser.finishFind() } }
        LaunchedEffect(query, browser) {
            if (query.isBlank()) {
                browser.finishFind()
                submitted = ""
            } else {
                delay(160)
                if (submitted != query) search(true)
            }
        }
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
            val info = progress
            if (info != null && info.markers.isNotEmpty()) {
                val accent = MaterialTheme.colorScheme.primary
                Canvas(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(5.dp)) {
                    info.markers.forEachIndexed { index, y ->
                        val active = index + 1 == info.current
                        drawRect(if (active) accent else accent.copy(alpha = .55f),
                            topLeft = androidx.compose.ui.geometry.Offset(0f, size.height * y),
                            size = androidx.compose.ui.geometry.Size(size.width, if (active) 5.dp.toPx() else 2.dp.toPx()))
                    }
                }
            }
            FeedbackSurface(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BrowserSearchField(query, {
                        query = PageReading.truncate(it)
                        submitted = ""
                        error = false
                        progress = null
                    }, "页内查找", Modifier.weight(1f).focusRequester(focus),
                        onSearch = { search(true) })
                    if (message.isNotEmpty()) Text(message, style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    IconButton({ search(false) }, enabled = query.isNotBlank()) { Icon(Icons.Outlined.ExpandLess, "上一处") }
                    IconButton({ search(true) }, enabled = query.isNotBlank()) { Icon(Icons.Outlined.ExpandMore, "下一处") }
                    IconButton(dismiss) { Icon(Icons.Outlined.Close, "结束查找") }
                }
            }
        }
        LaunchedEffect(Unit) { focus.requestFocus() }
        return
    }
    AdaptivePanel(command.label, dismiss) {
        Text(command.label, Modifier.padding(horizontal = 22.dp, vertical = 12.dp), style = MaterialTheme.typography.titleLarge)
        if (command == BrowserCommand.TEXT_SIZE) {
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
                if (available == false) Text("当前网页无法缩放", Modifier.padding(22.dp))
                return@AdaptivePanel
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ scale(percent - 10) }, enabled = percent > 60) { Icon(Icons.Outlined.Remove, "缩小") }
                PreferenceSlider(percent.toFloat(), { percent = it.toInt() }, modifier = Modifier.weight(1f),
                    range = 60f..220f, steps = 15, onValueChangeFinished = { scale(percent) })
                IconButton({ scale(percent + 10) }, enabled = percent < 220) { Icon(Icons.Outlined.Add, "放大") }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("此网站  $percent%", Modifier.weight(1f))
                TextButton({ scale(100) }, enabled = percent != 100) { Text("恢复默认") }
            }
        } else {
            var choices by remember { mutableStateOf<List<VideoChoice>?>(null) }
            var note by remember { mutableStateOf("") }
            var pending by remember { mutableStateOf<VideoChoice?>(null) }
            var alive by remember { mutableStateOf(true) }
            DisposableEffect(Unit) { onDispose { alive = false } }
            LaunchedEffect(Unit) {
                browser.listVideos { choices = it }
                delay(1400)
                if (choices == null) choices = emptyList()
            }
            LaunchedEffect(pending) {
                val item = pending ?: return@LaunchedEffect
                browser.chooseVideo(item) {
                    if (alive && pending == item) {
                        pending = null
                        if (it == null) note = "页面已变化，请重新选择"
                        else onChoose(it)
                    }
                }
                delay(1500)
                if (pending != null) { pending = null; note = "页面没有响应，请重试" }
            }
            if (choices == null || pending != null) BrowserProgress(Modifier.fillMaxWidth())
            if (choices?.isEmpty() == true) Text("没有可识别的视频。请在网页中播放后再试。", Modifier.padding(22.dp))
            if (note.isNotEmpty()) Text(note, Modifier.padding(16.dp))
            val itemScroll = rememberLazyListState()
            LazyColumn(state = itemScroll,
                modifier = Modifier.scrollSemantics(itemScroll).fillMaxWidth().heightIn(max = 460.dp)) {
                items(choices.orEmpty()) { choice ->
                    val duration = choice.seconds?.let { "%d:%02d".format(it / 60, it % 60) }
                    BrowserListItem(headlineContent = { Text(choice.title.ifBlank { "视频 " + (choice.index + 1) }, maxLines = 2) },
                        supportingContent = { Text(listOfNotNull(duration, if (choice.playing) "正在播放" else "在网页中定位").joinToString(" · ")) },
                        leadingContent = { Icon(Icons.Outlined.PlayCircle, null) },
                        modifier = Modifier.clickable(enabled = pending == null) { pending = choice },
                        containerColor = androidx.compose.ui.graphics.Color.Transparent)
                }
            }
        }
    }
}
