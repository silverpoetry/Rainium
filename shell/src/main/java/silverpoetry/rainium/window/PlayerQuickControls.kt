package silverpoetry.rainium.window

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.toggleable
import silverpoetry.rainium.browser.VideoAction
import silverpoetry.rainium.design.playbackSurface
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.design.R as Glyphs

/** Only the menu moves, never the video. Taps outside dismiss without seeking. */
@Composable
internal fun PlayerQuickControls(
    panel: PlayerPanel, options: BrowserPreferences, mode: PictureMode, scale: (PictureMode) -> Unit,
    open: (PlayerPanel?) -> Unit, quick: List<VideoTool>, invoke: (VideoTool) -> Unit, rate: Float, speed: (Int) -> Unit,
) {
    var afterClose by remember { mutableStateOf<(() -> Unit)?>(null) }
    val motion = rememberPanelMotion(true) {
        open(null)
        afterClose?.invoke()
    }
    fun finish(action: () -> Unit) {
        if (motion.closing) return
        afterClose = action
        motion.close()
    }
    val direction = LocalLayoutDirection.current
    val speeds = panel == PlayerPanel.SPEED
    val title = if (speeds) "播放速度" else "画面比例"
    BackHandler(onBack = motion::close)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Spacer(Modifier.matchParentSize().pointerInput(motion) { detectTapGestures { motion.close() } })
        val wide = maxWidth > maxHeight
        val width = if (wide) (maxWidth * .36f).coerceIn(260.dp, 304.dp) else 300.dp
        Column(Modifier.align(if (wide) Alignment.CenterEnd else Alignment.TopEnd)
            .windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp).width(width)
            .graphicsLayer {
                val progress = motion.progress
                alpha = progress
                translationX = (1f - progress) * 32.dp.toPx() * if (direction == LayoutDirection.Ltr) 1f else -1f
            }.blockMovingTouches(motion.closing).semantics { paneTitle = if (speeds) title else "播放选项" }
            .playbackSurface(RoundedCornerShape(26.dp), popup = true)
            .verticalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleSmall)
                IconButton(onClick = motion::close) {
                    Icon(painterResource(R.drawable.ic_close), "关闭播放选项", Modifier.size(21.dp))
                }
            }
            if (speeds) {
                Column(Modifier.padding(horizontal = 10.dp).selectableGroup()) {
                    for (line in VideoAction.speeds.chunked(4)) {
                        Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (choice in line) {
                                Choice(choice.rateLabel, choice.percent == (rate * 100).toInt()) {
                                    finish { speed(choice.percent) }
                                }
                            }
                        }
                    }
                }
            } else {
                Row(Modifier.padding(horizontal = 12.dp).selectableGroup()
                    .background(Color.White.copy(alpha = .11f), CircleShape).padding(3.dp)) {
                    PictureMode.entries.forEach { option ->
                        Choice(option.title, option == mode) { finish { scale(option) } }
                    }
                }
                for (line in quick.chunked(2)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                        for (tool in line) {
                            QuickAction(tool.icon, tool.label) { finish { invoke(tool) } }
                        }
                    }
                }
                DividerLine()
                QuickToggle("保持亮屏", options, Option.SCREEN_ON)
                DividerLine()
                QuickLink(R.drawable.ic_edit, "编辑工具栏") { finish { open(PlayerPanel.EDIT) } }
                QuickLink(R.drawable.ic_settings, "全部播放设置") { finish { open(PlayerPanel.DETAILS) } }
            }
        }
    }
}

@Composable
private fun DividerLine() {
    HorizontalDivider(Modifier.padding(horizontal = 18.dp), color = Color.White.copy(alpha = .16f))
}

@Composable
private fun RowScope.Choice(label: String, selected: Boolean, choose: () -> Unit) {
    Box(Modifier.weight(1f).clip(CircleShape)
        .background(if (selected) Color.White.copy(alpha = .95f) else Color.Transparent)
        .selectable(selected, role = Role.RadioButton, onClick = choose).heightIn(min = 42.dp)
        .padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
        Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) Color(0xFF17191D) else Color.White)
    }
}

@Composable
private fun QuickToggle(label: String, options: BrowserPreferences, option: Option) {
    val checked = options[option]
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch) { options.set(option, it) }
        .padding(horizontal = 18.dp).heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked, onCheckedChange = null, colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White, checkedTrackColor = Color(0xFF5083F6),
            uncheckedBorderColor = Color.Transparent, uncheckedThumbColor = Color.White,
            uncheckedTrackColor = Color.White.copy(.24f)))
    }
}

@Composable
private fun QuickLink(icon: Int, label: String, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = click)
        .heightIn(min = 48.dp).padding(horizontal = 18.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), null, Modifier.size(20.dp))
        Text(label, Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.bodyMedium)
        Icon(painterResource(Glyphs.drawable.ic_arrow), null, Modifier.size(16.dp), tint = Color.White.copy(.68f))
    }
}

@Composable
private fun RowScope.QuickAction(icon: Int, label: String, onClick: () -> Unit) {
    Row(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onClick)
        .heightIn(min = 52.dp).padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), null, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}
