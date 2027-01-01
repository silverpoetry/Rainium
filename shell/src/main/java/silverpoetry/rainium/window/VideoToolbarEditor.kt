package silverpoetry.rainium.window

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.design.rememberReorderSlots
import silverpoetry.rainium.design.reorderSlot

@Composable
internal fun VideoToolbarEditor(options: BrowserPreferences) {
    val layout = options.tools
    Text("拖动右侧手柄排序。移出顶栏的工具仍可在播放选项中使用。",
        Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium)
    Tools("播放器顶栏", layout.pinned, VideoToolbar.header) { options.arrange(layout.copy(pinned = it)) }
    Tools("播放器底栏", layout.bottom, VideoToolbar.transport, requiredTool = VideoTool.PLAY) { options.arrange(layout.copy(bottom = it)) }
    Tools("网页悬浮条", layout.inline, VideoToolbar.page, requiredTool = VideoTool.PLAYER) { options.arrange(layout.copy(inline = it)) }
    TextButton(onClick = { options.arrange(VideoToolbar()) }, enabled = layout != VideoToolbar()) {
        Text("恢复默认布局")
    }
}

@Composable
private fun Tools(title: String, pinned: List<VideoTool>, available: List<VideoTool>,
    requiredTool: VideoTool? = null, change: (List<VideoTool>) -> Unit) {
    val drag = rememberReorderSlots(pinned.size, pinned, vertical = true)
    val commit: (Int, Int) -> Unit = { from, to ->
        if (from != to) change(pinned.toMutableList().apply { add(to, removeAt(from)) })
    }
    SettingsGroup(title) {
        for (tool in pinned + (available - pinned.toSet())) key(tool) {
            val index = pinned.indexOf(tool)
            val chosen = index >= 0
            val reorder = chosen && pinned.size > 1
            val required = tool == requiredTool
            val modifier = if (reorder) Modifier.reorderSlot(index, drag, longPress = false,
                enabled = true, commit = commit).semantics {
                    customActions = buildList {
                        if (index > 0) add(CustomAccessibilityAction("向前移动") { drag.insert(index, index - 1, commit) })
                        if (index < pinned.lastIndex) add(CustomAccessibilityAction("向后移动") { drag.insert(index, index + 1, commit) })
                    }
                } else Modifier
            Row(modifier.fillMaxWidth().then(if (chosen && drag.source == index)
                Modifier.background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(16.dp))
                else Modifier), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).then(if (required) Modifier else Modifier.toggleable(chosen,
                    enabled = !drag.motion.active, role = Role.Checkbox) {
                    change(if (it) pinned + tool else pinned - tool)
                }).heightIn(min = 52.dp).padding(start = 16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(painterResource(tool.icon), null, Modifier.size(22.dp))
                    Text(tool.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    if (required) Text("固定", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else Checkbox(chosen, onCheckedChange = null)
                }
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    if (reorder) Icon(painterResource(R.drawable.ic_handle), "拖动排序",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
