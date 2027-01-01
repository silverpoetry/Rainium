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
import silverpoetry.rainium.design.FloatingSurface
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
internal fun VideoPill(video: PageVideo, tools: List<VideoTool>, visible: Boolean,
    launchPlayer: () -> Unit, chooseVideo: () -> Unit, perform: (VideoAction) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var offset by remember(video.token) { mutableStateOf(Offset.Zero) }
    var measured by remember { mutableStateOf(IntSize.Zero) }
    // A transient notice should not reset a user-positioned control.
    if (!visible) return
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(10.dp), contentAlignment = Alignment.BottomEnd) {
        val roomX = (constraints.maxWidth - measured.width).coerceAtLeast(0).toFloat()
        val roomY = (constraints.maxHeight - measured.height).coerceAtLeast(0).toFloat()
        fun fit(value: Offset) = Offset(value.x.coerceIn(-roomX, 0f), value.y.coerceIn(-roomY, 0f))
        FloatingSurface(Modifier.onSizeChanged { measured = it }.absoluteOffset {
            val position = fit(offset)
            IntOffset(position.x.roundToInt(), position.y.roundToInt())
        }, color = colors.surfaceContainerLowest) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp, 48.dp).semantics { contentDescription = "拖动视频控制面板" }
                    .pointerInput(roomX, roomY) {
                        detectDragGestures { event, delta ->
                            event.consume()
                            offset = fit(fit(offset) + delta)
                        }
                    }, contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_handle), null, tint = colors.onSurface.copy(.75f))
                }
                Row(Modifier.weight(1f, fill = false).browserHorizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (video.candidateCount > 1) IconButton(onClick = chooseVideo) {
                        Icon(painterResource(R.drawable.player_queue), "切换视频，共" + video.candidateCount + "个",
                            tint = colors.onSurface)
                    }
                    for (tool in tools) {
                        if (video.playerOnly && tool != VideoTool.PLAYER) continue
                        if (!video.seekable && (tool == VideoTool.BACK || tool == VideoTool.NEXT)) continue
                        when (tool) {
                            VideoTool.PLAYER -> IconButton(onClick = launchPlayer) {
                                Icon(painterResource(tool.icon), tool.label, tint = colors.onSurface)
                            }
                            VideoTool.PLAY -> IconButton(onClick = { perform(if (video.paused) PLAY else PAUSE) }) {
                                Icon(painterResource(if (video.paused) tool.icon else R.drawable.player_pause),
                                    if (video.paused) "继续" else "暂停", tint = colors.onSurface)
                            }
                            VideoTool.SPEED -> {
                                val next = VideoAction.speeds.firstOrNull { it.percent > video.speed * 100 } ?: NORMAL
                                TextButton(onClick = { perform(next) }, contentPadding = PaddingValues(horizontal = 4.dp),
                                    modifier = Modifier.widthIn(min = 48.dp).semantics { contentDescription = "切换播放速度" }) {
                                    Text(video.speed.toString().removeSuffix(".0") + "×", color = colors.onSurface)
                                }
                            }
                            VideoTool.BACK, VideoTool.NEXT -> IconButton(
                                onClick = { perform(if (tool == VideoTool.BACK) REWIND else FORWARD) }) {
                                Icon(painterResource(tool.icon), tool.label, tint = colors.onSurface)
                            }
                            else -> Unit
                        }
                    }
                }
                IconButton(onClick = { perform(DISMISS) }) {
                    Icon(painterResource(R.drawable.ic_close), "本页不再显示视频工具", tint = colors.onSurface)
                }
            }
        }
    }
}
