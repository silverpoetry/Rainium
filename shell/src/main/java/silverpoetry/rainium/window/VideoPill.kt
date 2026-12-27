package silverpoetry.rainium.window

import silverpoetry.rainium.design.browserHorizontalScroll
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.PageVideo
import silverpoetry.rainium.browser.VideoAction
import silverpoetry.rainium.browser.VideoAction.*

/** Inline controls leave the page focused and the original media element attached. */
@Composable
internal fun VideoPill(video: PageVideo, autoExpand: Boolean, visible: Boolean,
    launchPlayer: () -> Unit, perform: (VideoAction) -> Unit) {
    var expanded by remember(video.token) { mutableStateOf(video.playerOnly || autoExpand) }
    val colors = MaterialTheme.colorScheme
    val origin = video.externalOrigin?.takeIf { expanded && video.transferable }
    var offset by remember(video.token) { mutableStateOf(Offset.Zero) }
    var measured by remember { mutableStateOf(IntSize.Zero) }
    // A transient notice should not reset a user-positioned control.
    if (!visible) return
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(10.dp), contentAlignment = Alignment.BottomEnd) {
        val roomX = (constraints.maxWidth - measured.width).coerceAtLeast(0).toFloat()
        val roomY = (constraints.maxHeight - measured.height).coerceAtLeast(0).toFloat()
        fun fit(value: Offset) = Offset(value.x.coerceIn(-roomX, 0f), value.y.coerceIn(-roomY, 0f))
        Surface(Modifier.onSizeChanged { measured = it }.absoluteOffset {
            val position = fit(offset)
            IntOffset(position.x.roundToInt(), position.y.roundToInt())
        }, shape = RoundedCornerShape(26.dp), shadowElevation = 3.dp,
            color = colors.inverseSurface, contentColor = colors.inverseOnSurface) {
            Column(horizontalAlignment = Alignment.End) {
                if (origin != null) {
                    Text("视频来源  " + origin.authority,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
                        style = MaterialTheme.typography.labelMedium)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp, 48.dp).semantics { contentDescription = "拖动视频控制面板" }
                        .pointerInput(roomX, roomY) {
                            detectDragGestures { event, delta ->
                                event.consume()
                                offset = fit(fit(offset) + delta)
                            }
                        }, contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_handle), null, tint = colors.inverseOnSurface.copy(.75f))
                    }
                    Row(Modifier.weight(1f, fill = false).browserHorizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically) {
                        val buttons = ButtonDefaults.textButtonColors(contentColor = colors.inverseOnSurface)
                        if (video.playerOnly) {
                            TextButton(onClick = launchPlayer, colors = buttons, modifier = Modifier.widthIn(min = 112.dp)) {
                                Text("独立播放")
                            }
                        } else if (!expanded) {
                            TextButton(onClick = { expanded = true }, colors = buttons, modifier = Modifier.widthIn(min = 96.dp)) {
                                Text("视频控制")
                            }
                        } else {
                            TextButton(onClick = launchPlayer, colors = buttons, modifier = Modifier.widthIn(min = 64.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp)) {
                                Text("播放器", color = colors.inversePrimary, style = MaterialTheme.typography.titleSmall)
                            }
                            val action = if (video.paused) PLAY else PAUSE
                            TextButton(onClick = { perform(action) }, colors = buttons,
                                modifier = Modifier.widthIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 6.dp)) {
                                Text(if (video.paused) "继续" else "暂停")
                            }
                            if (video.seekable) {
                                for (step in listOf(REWIND, FORWARD)) {
                                    TextButton(onClick = { perform(step) }, colors = buttons,
                                        contentPadding = PaddingValues(horizontal = 6.dp), modifier = Modifier.widthIn(min = 48.dp)
                                        .semantics { contentDescription = if (step == REWIND) "后退十秒" else "前进十秒" }) {
                                        Text(if (step == REWIND) "−10" else "+10")
                                    }
                                }
                            }
                            val next = when {
                                video.speed < 1.5 -> FAST
                                video.speed < 2 -> DOUBLE
                                else -> NORMAL
                            }
                            TextButton(onClick = { perform(next) }, colors = buttons,
                                contentPadding = PaddingValues(horizontal = 6.dp), modifier = Modifier.widthIn(min = 48.dp)
                                    .semantics { contentDescription = "切换播放速度" }) {
                                Text(video.speed.toString().removeSuffix(".0") + "×")
                            }
                        }
                    }
                    IconButton(onClick = { if (expanded && !video.playerOnly) expanded = false else perform(DISMISS) }) {
                        Icon(painterResource(R.drawable.ic_close), if (expanded && !video.playerOnly) "收起视频控制" else "本页不再显示")
                    }
                }
            }
        }
    }
}
