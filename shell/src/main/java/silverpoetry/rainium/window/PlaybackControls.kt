package silverpoetry.rainium.window

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.design.playbackSurface
import silverpoetry.rainium.design.R as Glyphs
import silverpoetry.rainium.player.PlayerFrame

/** The two decoders only supply capabilities. This is the single owner of
 * toolbar placement, the active panel and the seek preview. */
@Composable
internal fun BoxWithConstraintsScope.PlaybackControls(
    frames: State<PlayerFrame?>, frame: PlaybackPresentation?, visible: Boolean, safe: PaddingValues, title: String,
    preview: SeekPreview?, hint: String?, options: BrowserPreferences, panel: PlayerPanel?,
    open: (PlayerPanel?) -> Unit, mode: PictureMode, scale: (PictureMode) -> Unit, exit: () -> Unit,
    lock: () -> Unit, pip: (() -> Unit)?, mini: (() -> Unit)?, speed: (Int) -> Unit,
    seek: (Int) -> Unit, toggle: () -> Unit, mute: () -> Unit,
) {
    if (hint != null) {
        GestureHint(hint, safe)
        if (preview != null && frame != null && frame.duration > 0) {
            SeekTrack(preview, frame.duration, Modifier.align(Alignment.BottomCenter).padding(safe))
        }
    }
    if (!visible && panel == null) return
    val space = maxWidth - safe.calculateLeftPadding(androidx.compose.ui.unit.LayoutDirection.Ltr) -
        safe.calculateRightPadding(androidx.compose.ui.unit.LayoutDirection.Ltr)
    val capacity = ((space.value - 140) / 52).toInt().coerceIn(0, 4)
    val placement = remember(options.tools, pip != null, mini != null, capacity) {
        options.tools.layout(pip != null, mini != null, capacity)
    }
    fun invoke(tool: VideoTool) {
        when (tool) {
            VideoTool.SPEED -> open(PlayerPanel.SPEED)
            VideoTool.PIP -> pip?.invoke()
            VideoTool.MINI -> mini?.invoke()
            else -> error("Inline tool in player")
        }
    }
    if (visible) {
        ScreenLock(locked = false, safe, lock)
        Row(Modifier.fillMaxWidth().padding(safe).padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f, fill = false).playbackSurface(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = exit) {
                    Icon(painterResource(Glyphs.drawable.ic_back), "返回网页")
                }
                if (space >= (236 + placement.bar.size * 52).dp && title.isNotBlank()) {
                    Text(title, Modifier.padding(end = 18.dp), style = MaterialTheme.typography.titleSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (frame != null) {
                Row(Modifier.playbackSurface().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    for (tool in placement.bar) {
                        if (tool == VideoTool.SPEED) {
                            TextButton({ invoke(tool) }, Modifier.width(56.dp).semantics { contentDescription = tool.label },
                                contentPadding = PaddingValues(0.dp)) {
                                Text(frame.speed.toString().removeSuffix(".0") + "×", color = Color.White, maxLines = 1)
                            }
                        } else IconButton({ invoke(tool) }) { Icon(painterResource(tool.icon), tool.label) }
                    }
                    IconButton(onClick = { open(PlayerPanel.QUICK) }) {
                        Icon(painterResource(R.drawable.ic_tune), "播放选项")
                    }
                }
            }
        }
        if (frame != null) PlaybackBar(frames, options.tools.bottom, space >= 540.dp, safe, Modifier.align(Alignment.BottomCenter),
            seek, toggle, mute)
    }
    if (panel != null) PlayerSettings(panel, options, mode, scale, open, placement.quick,
        ::invoke, frame?.speed ?: 1f, speed)
}

@Composable
internal fun BoxScope.ScreenLock(locked: Boolean, safe: PaddingValues, toggle: () -> Unit) {
    Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.CenterRight).padding(safe)
        .padding(horizontal = 16.dp).playbackSurface()) {
        IconButton(onClick = toggle) {
            Icon(painterResource(if (locked) R.drawable.player_lock else R.drawable.player_unlock),
                if (locked) "解锁画面" else "锁定画面", tint = Color.White)
        }
    }
}

@Composable
private fun PlaybackBar(frames: State<PlayerFrame?>, tools: List<VideoTool>, landscape: Boolean, safe: PaddingValues,
    modifier: Modifier, seek: (Int) -> Unit, toggle: () -> Unit, mute: () -> Unit) {
    val frame = frames.value ?: return
    var drag by remember(frame.duration) { mutableStateOf<Float?>(null) }
    val current = drag ?: frame.position.toFloat()
    val transport: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (tool in tools) when (tool) {
                VideoTool.PLAY -> IconButton(onClick = toggle) {
                    Icon(painterResource(if (frame.paused) R.drawable.player_play else R.drawable.player_pause),
                        if (frame.paused) "继续" else "暂停", Modifier.size(27.dp))
                }
                VideoTool.BACK -> if (frame.duration > 0) SkipButton(false) { seek(frame.position - 10000) }
                VideoTool.NEXT -> if (frame.duration > 0) SkipButton(true) { seek(frame.position + 10000) }
                VideoTool.AUDIO -> if (!landscape || tool != tools.last()) PlayerAudio(frame.muted, mute)
                else -> Unit
            }
        }
    }
    Column(modifier.padding(safe).padding(12.dp).widthIn(max = 920.dp).fillMaxWidth()
        .playbackSurface(RoundedCornerShape(28.dp)).padding(horizontal = 12.dp, vertical = 3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (landscape) transport()
            if (frame.duration == 0) Text("直播", Modifier.weight(1f)) else {
                val clock = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
                val total = remember(frame.duration) { timestamp(frame.duration) }
                val measurer = androidx.compose.ui.text.rememberTextMeasurer()
                val density = LocalDensity.current
                // Crossing 9:59 or 59:59 must not move the track under a finger.
                val timeWidth = remember(measurer, clock, total, density) {
                    with(density) { measurer.measure(total, clock, maxLines = 1).size.width.toDp() }
                }
                Text(timestamp(current.toInt()), Modifier.width(timeWidth), style = clock, maxLines = 1)
                PlayerTimeline(frame, current, drag != null, Modifier.weight(1f),
                    change = { drag = it },
                    finish = {
                        drag?.let { seek(it.toInt()) }
                        drag = null
                    })
                Text(total, Modifier.width(timeWidth), style = clock, maxLines = 1)
            }
            if (landscape && tools.last() == VideoTool.AUDIO) PlayerAudio(frame.muted, mute)
        }
        if (!landscape) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            transport()
        }
    }
}

@Composable
private fun SeekTrack(preview: SeekPreview, duration: Int, modifier: Modifier) {
    Row(modifier.padding(12.dp).widthIn(max = 920.dp).fillMaxWidth().playbackSurface()
        .padding(horizontal = 18.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        val style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
        Text(timestamp(preview.target), style = style)
        Canvas(Modifier.weight(1f).height(18.dp)) {
            val rtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
            fun point(time: Int) = Offset(progressX(time.toFloat(), duration, size.width, rtl), center.y)
            val end = point(preview.target)
            drawLine(Color.White.copy(.28f), point(0), point(duration), 4.dp.toPx(), StrokeCap.Round)
            drawLine(Color.White, point(0), end, 4.dp.toPx(), StrokeCap.Round)
            drawCircle(Color.White.copy(.62f), 3.dp.toPx(), point(preview.start))
            drawCircle(Color.White, 7.dp.toPx(), end)
        }
        Text(timestamp(duration), style = style)
    }
}

@Composable
private fun SkipButton(forward: Boolean, click: () -> Unit) {
    IconButton(onClick = click, modifier = Modifier.semantics {
        contentDescription = if (forward) "前进十秒" else "后退十秒"
    }) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(22.dp)) {
                val stroke = 1.8.dp.toPx()
                val x = if (forward) .63f else .37f
                drawArc(Color.White, if (forward) -38f else -142f, if (forward) 320f else -320f,
                    false, style = Stroke(stroke, cap = StrokeCap.Round))
                val tip = Offset(x * size.width, 0f)
                val step = if (forward) -stroke else stroke
                drawLine(Color.White, tip, tip + Offset(step, -stroke), stroke, StrokeCap.Round)
                drawLine(Color.White, tip, tip + Offset(step, stroke), stroke, StrokeCap.Round)
            }
            Text("10", style = MaterialTheme.typography.labelSmall)
        }
    }
}

internal fun timestamp(ms: Int): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    if (seconds >= 3600) return (seconds / 3600).toString() + ":" +
        (seconds / 60 % 60).toString().padStart(2, '0') + ":" + (seconds % 60).toString().padStart(2, '0')
    return (seconds / 60).toString() + ":" + (seconds % 60).toString().padStart(2, '0')
}

@Composable
internal fun PlayerAudio(muted: Boolean, toggle: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = toggle, modifier = modifier) {
        Icon(painterResource(if (muted) R.drawable.player_mute else R.drawable.player_volume),
            if (muted) "取消静音" else "静音")
    }
}
