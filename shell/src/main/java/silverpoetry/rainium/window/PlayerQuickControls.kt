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

/** Only the menu moves, never the video. Taps outside dismiss without seeking. */
@Composable
internal fun PlayerQuickControls(
    panel: PlayerPanel, options: BrowserPreferences, timer: PauseTimer, mode: PictureMode, scale: (PictureMode) -> Unit,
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
    var hold by remember(panel) { mutableStateOf(false) }
    val title = when {
        speeds -> "播放速度"
        hold -> "长按倍率"
        else -> "画面比例"
    }
    BackHandler { if (hold) hold = false else motion.close() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Spacer(Modifier.matchParentSize().pointerInput(motion) { detectTapGestures { motion.close() } })
        val wide = maxWidth > maxHeight
        val width = if (wide) (maxWidth * .39f).coerceIn(292.dp, 332.dp) else 324.dp
        Column(Modifier.align(if (wide) Alignment.CenterEnd else Alignment.TopEnd)
            .windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp).width(width)
            .graphicsLayer {
                val progress = motion.progress
                alpha = progress
                translationX = (1f - progress) * 32.dp.toPx() * if (direction == LayoutDirection.Ltr) 1f else -1f
            }.blockMovingTouches(motion.closing).semantics { paneTitle = if (speeds || hold) title else "播放选项" }
            .playbackSurface(RoundedCornerShape(26.dp), popup = true)
            .verticalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleSmall)
                IconButton(onClick = motion::close) {
                    Icon(painterResource(R.drawable.ic_close), "关闭播放选项", Modifier.size(21.dp))
                }
            }
            if (speeds || hold) {
                Column(Modifier.padding(horizontal = 10.dp).selectableGroup()) {
                    val rows = if (hold) VideoAction.holdSpeeds.chunked(3) else VideoAction.speeds.chunked(4)
                    for (line in rows) {
                        Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (choice in line) {
                                val selected = if (hold) options.holdRate == choice else choice.percent == (rate * 100).toInt()
                                Choice(choice.rateLabel, selected) {
                                    if (hold) {
                                        options.chooseRate(choice)
                                        hold = false
                                    } else finish { speed(choice.percent) }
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
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp)
                    .selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
                    Text("定时暂停", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 4.dp))
                    for (minutes in PauseTimer.presets) {
                        Choice(if (minutes == 0) "关" else "${minutes}分", timer.preset == minutes) {
                            timer.schedule(minutes, android.os.SystemClock.elapsedRealtime())
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickToggle("保持亮屏", options, Option.SCREEN_ON)
                    if (timer.allowBackground) QuickToggle("后台播放", options, Option.BACKGROUND)
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
                    QuickAction(R.drawable.player_rate, "长按 " + options.holdRate.rateLabel) { hold = true }
                    quick.firstOrNull()?.let { tool ->
                        QuickAction(tool.icon, tool.label) { finish { invoke(tool) } }
                    }
                }
                if (quick.size > 1) Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
                    for (tool in quick.drop(1)) {
                        QuickAction(tool.icon, tool.label) { finish { invoke(tool) } }
                    }
                }
                DividerLine()
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
                    QuickAction(R.drawable.ic_edit, "编辑工具栏") { finish { open(PlayerPanel.EDIT) } }
                    QuickAction(R.drawable.ic_settings, "全部播放设置") { finish { open(PlayerPanel.DETAILS) } }
                }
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
private fun RowScope.QuickToggle(label: String, options: BrowserPreferences, option: Option) {
    val checked = options[option]
    Row(Modifier.weight(1f).clip(CircleShape)
        .background(if (checked) Color(0xFF3267C8) else Color.White.copy(.12f))
        .toggleable(checked, role = Role.Switch) { options.set(option, it) }
        .heightIn(min = 44.dp).padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        if (checked) {
            Icon(painterResource(R.drawable.ic_check), null, Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(label, style = MaterialTheme.typography.bodyMedium)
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
