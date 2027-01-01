package silverpoetry.rainium.window

import silverpoetry.rainium.design.browserHorizontalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.LocalAccessibilityManager
import kotlinx.coroutines.delay
import androidx.compose.ui.geometry.Offset
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import silverpoetry.rainium.design.R as Glyphs
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.round
import silverpoetry.rainium.design.LocalPageInk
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

private const val PILL_IDLE_MILLIS = 3_000L

/** Fractions keep a dragged control reachable when the viewport changes.
 * Only the default location and the two edges auto-hide. */
@Stable
internal class VideoPillPosition {
    var x by mutableFloatStateOf(1f)
        private set
    var y by mutableFloatStateOf(1f)
        private set
    var tucked by mutableStateOf(false)
        private set

    private var touching by mutableStateOf(false)
    private var interaction by mutableIntStateOf(0)

    fun touch(down: Boolean) {
        touching = down
        // Even a down + up between two frames must restart the full timeout.
        if (down) interaction++
    }

    fun idleRequest(room: Float, edge: Float): Int? =
        if (touching || tucked || minOf(x, 1f - x) * room > edge) null else interaction

    fun tuckIfIdle(request: Int, room: Float, edge: Float) {
        if (idleRequest(room, edge) == request) tuck()
    }

    private fun tuck() {
        x = if (x < .5f) 0f else 1f
        tucked = true
    }

    fun toggle() {
        interaction++
        if (tucked) tucked = false else tuck()
    }

    fun move(dx: Float, dy: Float, roomX: Float, roomY: Float) {
        if (roomX > 0) x = (x + dx / roomX).coerceIn(0f, 1f)
        if (roomY > 0) y = (y + dy / roomY).coerceIn(0f, 1f)
    }

    fun release(dx: Float, dy: Float, room: Float, edge: Float) {
        if (kotlin.math.abs(dx) < edge || kotlin.math.abs(dx) < kotlin.math.abs(dy) * .45f) {
            if (tucked) tuck() // A vertical drag keeps the handle flush with its edge.
            return
        }
        val left = dx < 0 && x * room <= edge
        val right = dx > 0 && (1f - x) * room <= edge
        if (left || right) {
            x = if (left) 0f else 1f
            tucked = true
        } else if (tucked) tucked = false
    }
}

/** Inline controls leave the page focused and the original media element attached. */
@Composable
internal fun VideoPill(video: PageVideo, tools: List<VideoTool>, backdrop: DockBackdrop?,
    position: VideoPillPosition, bottom: Dp, chooseVideo: () -> Unit, launchPlayer: () -> Unit,
    perform: (VideoAction) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var origin by remember { mutableStateOf(IntOffset.Zero) }
    var measured by remember { mutableStateOf(IntSize.Zero) }
    // The viewport already excludes status bars and non-gesture navigation.
    BoxWithConstraints(Modifier.fillMaxSize().padding(top = 6.dp, bottom = bottom + 6.dp)) {
        val tuck by animateFloatAsState(if (position.tucked) 1f else 0f, spring(.9f, 600f), label = "贴边")
        val inset = with(density) { (10.dp.toPx() * (1f - tuck)).roundToInt() }
        val roomX = (constraints.maxWidth - measured.width - 2 * inset).coerceAtLeast(0).toFloat()
        val roomY = (constraints.maxHeight - measured.height).coerceAtLeast(0).toFloat()
        val room by rememberUpdatedState(Offset(roomX, roomY))
        val edge = with(density) { 24.dp.toPx() }
        val timeout = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
            PILL_IDLE_MILLIS, containsIcons = true, containsText = true, containsControls = true) ?: PILL_IDLE_MILLIS
        // A changing playback clock, speed or backdrop must not re-arm the timer.
        val request = position.idleRequest(roomX, edge)
        if (request != null) LaunchedEffect(position, request, timeout) {
            delay(timeout)
            position.tuckIfIdle(request, room.x, edge)
        }
        val pageColor = pageInk(backdrop, origin, measured)
        val ink = pageColor ?: colors.onSurface
        CompositionLocalProvider(LocalPageInk provides pageColor) {
            FloatingSurface(Modifier.widthIn(max = (maxWidth - 20.dp).coerceAtLeast(0.dp))
                .absoluteOffset { IntOffset(inset + (position.x * room.x).roundToInt(), (position.y * room.y).roundToInt()) }
                .pointerInput(position) {
                    // Observe the whole strip without consuming button, horizontal scroll or drag events.
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        position.touch(true)
                        try {
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                            } while (event.changes.any { it.pressed })
                        } finally {
                            position.touch(false)
                        }
                    }
                }
                .onGloballyPositioned {
                    origin = it.positionInWindow().round()
                    measured = it.size
                },
                color = colors.surfaceContainerLowest) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val label = if (position.tucked) "展开视频工具栏" else "收起视频工具栏"
                    Box(Modifier.size(44.dp, 48.dp).semantics { contentDescription = label }
                        .pointerInput(position, edge) {
                            var moved = Offset.Zero
                            detectDragGestures(onDragStart = { moved = Offset.Zero },
                                onDragEnd = { position.release(moved.x, moved.y, room.x, edge) }) { event, delta ->
                                event.consume()
                                moved += delta
                                position.move(delta.x, delta.y, room.x, room.y)
                            }
                        }.clickable(role = Role.Button, onClickLabel = label, onClick = position::toggle),
                        contentAlignment = Alignment.Center) {
                        if (position.tucked) Icon(painterResource(Glyphs.drawable.ic_arrow), null,
                            Modifier.size(20.dp).graphicsLayer { scaleX = if ((position.x > .5f) != rtl) -1f else 1f },
                            tint = ink)
                        else Icon(painterResource(R.drawable.ic_handle), null, tint = ink.copy(.75f))
                    }
                    AnimatedVisibility(!position.tucked, modifier = Modifier.weight(1f, fill = false),
                        enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.weight(1f, fill = false).browserHorizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically) {
                                if (video.candidateCount > 1) IconButton(onClick = chooseVideo) {
                                    Icon(painterResource(R.drawable.player_queue), "切换视频，共" + video.candidateCount + "个",
                                        tint = ink)
                                }
                                for (tool in tools) {
                                    if (video.playerOnly && tool != VideoTool.PLAYER) continue
                                    if (!video.seekable && (tool == VideoTool.BACK || tool == VideoTool.NEXT)) continue
                                    when (tool) {
                                        VideoTool.PLAYER -> IconButton(onClick = launchPlayer) {
                                            Icon(painterResource(tool.icon), tool.label, tint = ink)
                                        }
                                        VideoTool.PLAY -> IconButton(onClick = { perform(if (video.paused) PLAY else PAUSE) }) {
                                            PlayPauseGlyph(video.paused, tint = ink)
                                        }
                                        VideoTool.SPEED -> {
                                            val next = VideoAction.speeds.firstOrNull { it.percent > video.speed * 100 } ?: NORMAL
                                            TextButton(onClick = { perform(next) }, contentPadding = PaddingValues(horizontal = 4.dp),
                                                modifier = Modifier.widthIn(min = 48.dp).semantics { contentDescription = "切换播放速度" }) {
                                                Text(video.speed.toString().removeSuffix(".0") + "×", color = ink)
                                            }
                                        }
                                        VideoTool.BACK, VideoTool.NEXT -> IconButton(
                                            onClick = { perform(if (tool == VideoTool.BACK) REWIND else FORWARD) }) {
                                            Icon(painterResource(tool.icon), tool.label, tint = ink)
                                        }
                                        else -> Unit
                                    }
                                }
                            }
                            IconButton(onClick = { perform(DISMISS) }) {
                                Icon(painterResource(R.drawable.ic_close), "本页不再显示视频工具", tint = ink)
                            }
                        }
                    }
                }
            }
        }
    }
}
