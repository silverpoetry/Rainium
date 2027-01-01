package silverpoetry.rainium.window

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.design.R as Glyphs
import silverpoetry.rainium.design.rememberReorderSlots
import silverpoetry.rainium.design.reorderSlot

private val Selected = Color(0xFF397EFA)
private val DraftSaver = listSaver<VideoDraft, String>(
    save = { draft ->
        listOf(draft.top, draft.bottom, draft.page).map { row ->
            row.order.joinToString(",") { (if (it in row.shown) "+" else "-") + it.name }
        }
    },
    restore = { rows ->
        fun row(index: Int, fixed: VideoTool? = null): ToolSlots {
            val names = rows[index].split(',')
            val order = names.map { VideoTool.valueOf(it.drop(1)) }
            return ToolSlots(order, order.filterIndexed { i, _ -> names[i].startsWith('+') }.toSet(), fixed)
        }
        VideoDraft(row(0), row(1, VideoTool.PLAY), row(2, VideoTool.PLAYER))
    },
)

/** This screen owns only a draft. Both settings and the active player use it. */
@Composable
internal fun VideoToolbarEditor(options: BrowserPreferences, backLabel: String, back: () -> Unit) {
    var draft by rememberSaveable(stateSaver = DraftSaver) { mutableStateOf(VideoDraft(options.tools)) }
    var web by rememberSaveable { mutableStateOf(false) }
    Surface(Modifier.fillMaxSize().semantics { paneTitle = "编辑工具栏" },
        color = Color(0xFF0D0F13), contentColor = Color.White) {
        BoxWithConstraints(Modifier.safeDrawingPadding().padding(horizontal = 10.dp)) {
            val wide = maxWidth >= 516.dp
            val narrow = maxWidth < 360.dp
            val tight = maxHeight < 340.dp
            Column(Modifier.fillMaxSize().padding(vertical = if (tight) 0.dp else 8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = back) { Icon(painterResource(Glyphs.drawable.ic_back), backLabel) }
                    Text(if (web) "网页悬浮条" else if (wide) "视频标题示意" else if (narrow) "编辑" else "编辑工具栏",
                        Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall)
                    if (!web) {
                        EditableTools(draft.top, "播放器顶栏", update = { draft = draft.copy(top = it) })
                        Icon(painterResource(R.drawable.ic_tune), "播放选项，固定", Modifier.padding(12.dp).size(24.dp))
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (!web) Icon(painterResource(R.drawable.player_unlock), "画面锁，固定",
                        Modifier.align(Alignment.CenterEnd).padding(end = 6.dp)
                            .background(Color.White.copy(.08f), CircleShape).padding(12.dp).size(24.dp))
                    Column(Modifier.padding(horizontal = if (web) 0.dp else 52.dp)
                        .verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(if (tight) 4.dp else 13.dp)) {
                        Row(Modifier.selectableGroup().background(Color.White.copy(.1f), CircleShape).padding(3.dp)) {
                            for (page in listOf(false, true)) {
                                val chosen = page == web
                                Box(Modifier.clip(CircleShape)
                                    .background(if (chosen) Color.White else Color.Transparent)
                                    .selectable(chosen, role = Role.Tab) { web = page }
                                    .heightIn(min = 40.dp).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                                    Text(if (page) "网页悬浮条" else "播放器", color = if (chosen) Color.Black else Color.White,
                                        style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                        Text("轻点勾选，长按拖动排序", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(.76f))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TextButton(back, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) { Text("取消") }
                            Button(onClick = { options.arrange(draft.layout()); back() },
                                colors = ButtonDefaults.buttonColors(containerColor = Selected, contentColor = Color.White)) {
                                Text("完成编辑")
                            }
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().padding(vertical = if (tight) 0.dp else 4.dp)) {
                    if (web) {
                        Row(Modifier.align(Alignment.CenterEnd).background(Color.White.copy(.12f), CircleShape)
                            .padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(R.drawable.ic_handle), "拖动悬浮条，固定", Modifier.padding(horizontal = 7.dp).size(20.dp))
                            EditableTools(draft.page, "网页悬浮条", inline = true, update = { draft = draft.copy(page = it) })
                            Icon(painterResource(R.drawable.ic_close), "关闭，固定", Modifier.padding(horizontal = 7.dp).size(20.dp))
                        }
                    } else {
                        Column(Modifier.align(Alignment.Center).widthIn(max = 920.dp).fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            if (!wide) SampleTimeline(Modifier.fillMaxWidth())
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                EditableTools(draft.bottom, "播放器底栏", timeline = wide, update = { draft = draft.copy(bottom = it) })
                            }
                        }
                    }
                }
            }
            TextButton(onClick = { draft = VideoDraft(VideoToolbar()) },
                modifier = Modifier.align(Alignment.CenterStart),
                colors = ButtonDefaults.textButtonColors(contentColor = Color.White.copy(.8f)),
                contentPadding = PaddingValues(horizontal = 4.dp)) {
                Text("重置", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun SampleTimeline(modifier: Modifier) {
    Row(modifier.padding(horizontal = 12.dp).heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("1:20", style = MaterialTheme.typography.labelMedium)
        Box(Modifier.weight(1f)) { PlaybackTrack(80000f, 360000, 148000, false) }
        Text("6:00", style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun RowScope.EditableTools(row: ToolSlots, title: String, inline: Boolean = false,
    timeline: Boolean = false, update: (ToolSlots) -> Unit) {
    val slots = rememberReorderSlots(row.order.size, row.order, horizontalRow = true)
    val commit: (Int, Int) -> Unit = { from, to -> update(row.move(from, to)) }
    val trailingAudio = row.order.last() == VideoTool.AUDIO
    for ((index, tool) in row.order.withIndex()) key(tool) {
        if (timeline && trailingAudio && tool == VideoTool.AUDIO) SampleTimeline(Modifier.weight(1f))
        val checked = tool in row.shown
        val fixed = tool == row.fixed
        val shape = RoundedCornerShape(12.dp)
        val active = slots.source == index
        Box(Modifier.size(48.dp).reorderSlot(index, slots, longPress = true, enabled = true, commit = commit)
            .semantics(mergeDescendants = true) {
                contentDescription = title + "，" + tool.label
                if (fixed) stateDescription = "始终显示"
                customActions = buildList {
                    if (index > 0) add(CustomAccessibilityAction("向前移动") { slots.insert(index, index - 1, commit) })
                    if (index < row.order.lastIndex) add(CustomAccessibilityAction("向后移动") { slots.insert(index, index + 1, commit) })
                }
            }.then(if (fixed) Modifier else Modifier.clip(shape)
                .toggleable(checked, enabled = !slots.motion.active, role = Role.Checkbox) { update(row.toggle(tool)) })
            .background(if (active) Selected.copy(.48f) else Color.Transparent, shape), contentAlignment = Alignment.Center) {
            Box(Modifier.size(39.dp).then(if (fixed) Modifier else Modifier.border(1.dp, Color.White.copy(.23f), shape))
                .alpha(if (checked) 1f else .42f), contentAlignment = Alignment.Center) {
                when {
                    tool == VideoTool.SPEED -> Text("1×", style = MaterialTheme.typography.labelLarge)
                    !inline && tool in listOf(VideoTool.BACK, VideoTool.NEXT) -> SkipGlyph(tool == VideoTool.NEXT)
                    else -> Icon(painterResource(tool.icon), null, Modifier.size(23.dp))
                }
            }
            if (!fixed) Box(Modifier.align(Alignment.TopEnd).size(16.dp)
                .background(if (checked) Selected else Color(0xFF24272B), CircleShape)
                .border(1.dp, if (checked) Selected else Color.White.copy(.6f), CircleShape), contentAlignment = Alignment.Center) {
                if (checked) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(12.dp))
            }
        }
    }
    if (timeline && !trailingAudio) SampleTimeline(Modifier.weight(1f))
}
