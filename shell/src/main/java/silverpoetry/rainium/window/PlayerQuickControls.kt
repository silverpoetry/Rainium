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

/** A short-lived part of the playback controls. Only this panel moves.
 * Leave the decoder surface and the brightness of the rest of the picture alone. */
@Composable
internal fun PlayerQuickControls(
    mode: PictureMode, scale: (PictureMode) -> Unit, open: (PlayerPanel?) -> Unit,
    lock: () -> Unit, pip: (() -> Unit)?,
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
    BackHandler(onBack = motion::close)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Keep taps outside the menu from reaching play/pause and seeking.
        Spacer(Modifier.matchParentSize().pointerInput(motion) { detectTapGestures { motion.close() } })
        val wide = maxWidth > maxHeight
        val width = if (wide) (maxWidth * .36f).coerceIn(248.dp, 288.dp) else 288.dp
        Surface(
            modifier = Modifier.align(if (wide) Alignment.CenterEnd else Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp).width(width)
                .graphicsLayer {
                    val progress = motion.progress
                    alpha = progress
                    translationX = (1f - progress) * 32.dp.toPx() *
                        if (direction == LayoutDirection.Ltr) 1f else -1f
                }.blockMovingTouches(motion.closing).semantics { paneTitle = "播放选项" },
            shape = RoundedCornerShape(24.dp), color = Color(0xE51A1C20), contentColor = Color.White,
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("画面比例", Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleSmall)
                    IconButton(onClick = motion::close) {
                        Icon(painterResource(R.drawable.ic_close), "关闭播放选项", Modifier.size(21.dp))
                    }
                }
                Row(Modifier.padding(horizontal = 12.dp).selectableGroup()
                    .background(Color.White.copy(alpha = .09f), CircleShape).padding(3.dp)) {
                    PictureMode.entries.forEach { option ->
                        val selected = option == mode
                        Box(Modifier.weight(1f).clip(CircleShape)
                            .background(if (selected) Color.White.copy(alpha = .94f) else Color.Transparent)
                            .selectable(selected, role = Role.RadioButton) { finish { scale(option) } }
                            .heightIn(min = 42.dp).padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center) {
                            Text(option.title, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) Color(0xFF17191D) else Color.White)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                    QuickAction(R.drawable.player_lock, "锁定画面") { finish(lock) }
                    if (pip != null) QuickAction(R.drawable.ic_pip, "画中画") { finish(pip) }
                }
                HorizontalDivider(Modifier.padding(horizontal = 18.dp), color = Color.White.copy(alpha = .14f))
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) {
                    finish { open(PlayerPanel.DETAILS) }
                }.heightIn(min = 52.dp).padding(horizontal = 18.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_settings), null, Modifier.size(20.dp))
                    Text("全部播放设置", Modifier.weight(1f).padding(horizontal = 10.dp),
                        style = MaterialTheme.typography.bodyMedium)
                    Icon(painterResource(Glyphs.drawable.ic_arrow), null, Modifier.size(16.dp),
                        tint = Color.White.copy(alpha = .68f))
                }
            }
        }
    }
}

@Composable
private fun RowScope.QuickAction(icon: Int, label: String, onClick: () -> Unit) {
    Row(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onClick)
        .heightIn(min = 58.dp).padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), null, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}
