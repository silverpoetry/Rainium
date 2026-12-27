package silverpoetry.rainium.window

import android.graphics.SurfaceTexture
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import android.view.TextureView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import silverpoetry.rainium.browser.VideoHandoff
import silverpoetry.rainium.player.NativePlayback
import silverpoetry.rainium.player.PlayerFrame

@Composable
internal fun PlayerOverlay(lease: VideoHandoff, window: android.view.Window?,
    bindController: WindowMedia?, options: BrowserPreferences,
    pageTitle: String, origin: String?, minimized: Boolean, minimize: (Boolean) -> Unit, dismiss: () -> Unit) {
    val context = LocalContext.current
    var playback by remember { mutableStateOf<NativePlayback?>(null) }
    val frames = remember(lease) { mutableStateOf<PlayerFrame?>(null) }
    val frame = remember(frames) { frames.presentation() }.value
    val output = remember { arrayOfNulls<android.view.Surface>(1) }
    var settings by remember { mutableStateOf(false) }
    var textureView by remember { mutableStateOf<PictureView?>(null) }
    val title = remember(lease.videoTitle, pageTitle, origin) { mediaLabel(lease.videoTitle, pageTitle, origin) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val background = bindController != null && options[Option.BACKGROUND]
    DisposableEffect(lifecycle, playback, background) {
        val active = playback
        fun sync() { active?.allowPlayback(background || lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
        val watcher = LifecycleEventObserver { _, _ -> sync() }
        lifecycle.addObserver(watcher)
        sync()
        onDispose { lifecycle.removeObserver(watcher) }
    }
    if (bindController != null && frame != null) {
        val card = rememberMediaCard(title, origin, textureView, options)
        SystemPlayback(checkNotNull(playback), frames, card, bindController)
    }
    val brightness = rememberPlayerBrightness(window)
    val systemGestureInsets = rememberPlayerGestureInsets()
    var feedback by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<SeekPreview?>(null) }
    var disposed by remember { mutableStateOf(false) }
    val chrome = remember(lease) { PlayerChrome() }
    val automaticWide = remember { options[Option.AUTO_WIDE] }
    var fixedWide by remember(lease) { mutableStateOf<Boolean?>(null) }
    var mode by remember(lease) { mutableStateOf(PictureMode.FIT) }
    var locked by remember(lease) { mutableStateOf(false) }
    fun unlock() {
        locked = false
        if (!chrome.visible) chrome.toggle()
    }
    val playing = frame?.paused == false
    chrome.AutoHide((playing || locked) && !settings)
    val picture = remember(frame?.width, frame?.height, mode) {
        Picture(frame?.width?.takeIf { it > 0 } ?: 16, frame?.height?.takeIf { it > 0 } ?: 9, mode)
    }
    val pip = rememberPictureInPicture(bindController != null, playing && !settings && options[Option.AUTO_PIP],
        picture.takeIf { frame != null })
    val compact = minimized && !pip.active
    val controls = !compact && !pip.hideControls && !locked && (chrome.visible || !playing)
    val automatic = automaticWide && frame?.let { it.width > it.height && it.height > 0 } == true
    PlayerOrientation(if (minimized) null else fixedWide ?: true.takeIf { automatic })
    var shift by remember(lease) { mutableStateOf(Offset.Zero) }
    fun exit() {
        val active = playback
        if (active == null) dismiss() else active.close()
    }
    BackHandler(enabled = !minimized) { if (locked) unlock() else exit() }
    DisposableEffect(lease) {
        onDispose {
            disposed = true
            playback?.close() ?: lease.release(null, true)
            output[0]?.release()
            output[0] = null
        }
    }
    MaterialTheme(colorScheme = darkColorScheme()) {
        BoxWithConstraints(Modifier.fillMaxSize().then(if (compact) Modifier.safeDrawingPadding().padding(12.dp) else Modifier),
            contentAlignment = Alignment.TopEnd) {
            val viewport = if (compact) {
                val width = minOf(maxWidth, 304.dp, maxHeight * 1.45f)
                val height = width * (9f / 16)
                val maxX = with(LocalDensity.current) { (maxWidth - width).toPx().coerceAtLeast(0f) }
                val maxY = with(LocalDensity.current) { (maxHeight - height).toPx().coerceAtLeast(0f) }
                fun fit(offset: Offset) = Offset(offset.x.coerceIn(-maxX, 0f), offset.y.coerceIn(0f, maxY))
                Modifier.absoluteOffset {
                    val at = fit(shift)
                    IntOffset(at.x.roundToInt(), at.y.roundToInt())
                }.size(width, height).pointerInput(maxX, maxY) {
                    detectDragGestures { change, delta ->
                        change.consume()
                        shift = fit(fit(shift) + delta)
                    }
                }
            } else Modifier.fillMaxSize()
            Surface(viewport, shape = androidx.compose.foundation.shape.RoundedCornerShape(if (compact) 18.dp else 0.dp),
                shadowElevation = if (compact) 6.dp else 0.dp, color = Color.Black, contentColor = Color.White) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val landscape = maxWidth > maxHeight
                    val showTitle = maxWidth > 500.dp
                    val inlineControls = landscape && maxWidth >= 540.dp
                    val cutout = WindowInsets.displayCutout
                    val density = LocalDensity.current
                    val direction = LocalLayoutDirection.current
                    val safe = with(density) {
                        val l = cutout.getLeft(this, direction).toDp()
                        val r = cutout.getRight(this, direction).toDp()
                        val t = cutout.getTop(this).toDp()
                        val b = cutout.getBottom(this).toDp()
                        PaddingValues(l, t, r, b)
                    }
                    Box(Modifier.fillMaxSize().pointerInput(chrome) { chrome.observe(this) }) {
                        val rate = frame?.let { it.speed.toString().removeSuffix(".0") + "×" }
                        // Controls are siblings of the full viewport. Never remeasure the decoder
                        // output to accommodate controls, feedback, or the loading indicator.
                        Box(Modifier.fillMaxSize().then(pip.viewport), contentAlignment = Alignment.Center) {
                            val current = frame
                            AndroidView(modifier = Modifier.pictureBounds(picture), update = { view ->
                                view.picture = picture
                                view.keepScreenOn = playing && options[Option.SCREEN_ON]
                                if (rate != null) {
                                    val label = if (current.paused) "已暂停" else if (current.waiting) "缓冲中" else if (current.boosted) "加速中" else "播放中"
                                    if (android.os.Build.VERSION.SDK_INT >= 30) {
                                        view.stateDescription = "媒体音量 " + Math.round(current.volume * 100) + "%" +
                                            if (controls) "，控制栏已显示" else "，控制栏已隐藏"
                                    }
                                    view.contentDescription = if (locked) "画面已锁定，轻点显示解锁按钮" else feedback ?: preview?.let { "跳转至 " + timestamp(it.target) }
                                        ?: ("视频画面，" + label + "，" + rate)
                                }
                            }, factory = { host ->
                                PictureView(host).apply {
                                    textureView = this
                                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                        override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                                            if (disposed) return
                                            val surface = android.view.Surface(texture)
                                            output[0] = surface
                                            playback?.let { it.output(surface); return }
                                            val player = NativePlayback(context.applicationContext, lease, { frames.value = it }) { failed ->
                                                if (!disposed) {
                                                    if (failed) Toast.makeText(context, "无法使用播放器，已返回网页", Toast.LENGTH_SHORT).show()
                                                    dismiss()
                                                }
                                            }
                                            playback = player
                                            player.start(surface)
                                        }

                                        override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit
                                        override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                                        override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                                            playback?.output(null)
                                            output[0]?.release()
                                            output[0] = null
                                            return true
                                        }
                                    }
                                }
                            })
                            if (locked && !pip.hideControls) {
                                Box(Modifier.fillMaxSize().pointerInput(chrome) {
                                    detectTapGestures(onTap = { chrome.toggle() }, onLongPress = {})
                                })
                                if (chrome.visible) {
                                    FilledTonalButton(onClick = ::unlock,
                                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp)) { Text("解锁") }
                                }
                            } else if (current != null && !pip.hideControls && compact) {
                                Box(Modifier.fillMaxSize().pointerInput(playback) {
                                    detectTapGestures(onDoubleTap = { playback?.toggle() })
                                })
                            } else if (current != null && !pip.hideControls) {
                                Box(Modifier.fillMaxSize().playerGestures(checkNotNull(playback), { frames.value },
                                    brightness, chrome, options, { feedback = it }, { preview = it }, systemGestureInsets))
                            }
                        }
                        val current = frame
                        val hint = feedback ?: preview?.let { timestamp(it.target) + " / " + timestamp(current?.duration ?: 0) }
                            ?: rate?.takeIf { current.boosted }?.let { it + "  松手恢复" }
                        if (compact && !pip.hideControls) {
                            Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(.75f), Color.Transparent))),
                                verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { minimize(false) }) { Icon(painterResource(R.drawable.player_rotate), "返回全屏") }
                                Spacer(Modifier.weight(1f))
                                Icon(painterResource(R.drawable.ic_handle), "拖动小窗")
                                Spacer(Modifier.weight(1f))
                                IconButton(onClick = ::exit) { Icon(painterResource(R.drawable.ic_close), "关闭小窗") }
                            }
                            if (current != null) {
                                PlayerAudio(current.muted, { playback?.mute() }, Modifier.align(Alignment.BottomEnd)
                                    .padding(end = 4.dp, bottom = 5.dp).background(Color.Black.copy(.45f), CircleShape))
                                IconButton(onClick = { playback?.toggle() }, modifier = Modifier.align(Alignment.Center)
                                    .background(Color.Black.copy(.45f), CircleShape)) {
                                    Icon(painterResource(if (current.paused) R.drawable.player_play else R.drawable.player_pause),
                                        if (current.paused) "继续" else "暂停")
                                }
                                LinearProgressIndicator(progress = { (frames.value?.position ?: 0).toFloat() / current.duration.coerceAtLeast(1) },
                                    modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter).height(3.dp),
                                    color = Color.White, trackColor = Color.White.copy(.25f))
                            }
                        }
                        if (controls) {
                            PlayerHeader(safe, rate, mode, if (landscape) "竖屏" else "横屏",
                                title.takeIf { showTitle }, { settings = true },
                                ::exit, { locked = true }, { mode = mode.next() }, { playback?.cycleSpeed() },
                                { fixedWide = !landscape }, pip.enter?.let { enter -> {
                                    if (!enter()) Toast.makeText(context, "请在系统设置中允许画中画", Toast.LENGTH_SHORT).show()
                                } })
                        }
                        if (current == null && !pip.hideControls) {
                            CircularProgressIndicator(Modifier.align(Alignment.Center).size(36.dp), color = Color.White)
                        } else if (controls && current != null) {
                            PlayerControls(frames, checkNotNull(playback), preview, inlineControls, safe,
                                Modifier.align(Alignment.BottomCenter)) { minimize(true) }
                        }
                        if (hint != null && !pip.hideControls) Box(Modifier.align(Alignment.Center)) { GestureHint(hint) }
                        if (settings && !pip.hideControls) PlayerSettings(options, { settings = false }, safe)
                    }
                }
            }
        }
    }
}

@Composable
internal fun PlayerHeader(safe: PaddingValues, rate: String?, mode: PictureMode, orientation: String,
    title: String?, preferences: () -> Unit, exit: () -> Unit,
    lock: () -> Unit, scale: () -> Unit, speed: () -> Unit, rotate: () -> Unit, pip: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(.82f), Color.Transparent)))
        .padding(safe).padding(start = 8.dp, end = 8.dp, top = 2.dp, bottom = 22.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = exit) {
            Icon(painterResource(silverpoetry.rainium.design.R.drawable.ic_back), "返回网页")
        }
        Box(Modifier.weight(1f)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleMedium,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        if (rate != null) {
            if (pip != null) IconButton(onClick = pip) { Icon(painterResource(R.drawable.ic_pip), "画中画") }
            IconButton(onClick = preferences) { Icon(painterResource(R.drawable.ic_tune), "播放设置") }
            IconButton(onClick = lock) { Icon(painterResource(R.drawable.player_lock), "锁定画面") }
            TextButton(onClick = scale, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text(mode.title, color = Color.White, maxLines = 1)
            }
            TextButton(onClick = speed, modifier = Modifier.width(54.dp), contentPadding = PaddingValues(0.dp)) {
                Text(rate, color = Color.White, maxLines = 1)
            }
            IconButton(onClick = rotate) { Icon(painterResource(R.drawable.player_rotate), orientation) }
        }
    }
}

@Composable
private fun PlayerControls(frames: State<PlayerFrame?>, player: NativePlayback, preview: SeekPreview?,
    landscape: Boolean, safe: PaddingValues, modifier: Modifier, minimize: () -> Unit) {
    PlaybackBar(frames, preview, landscape, safe, modifier, player::seek, player::toggle, player::mute, minimize)
}

@Composable
internal fun PlaybackBar(frames: State<PlayerFrame?>, preview: SeekPreview?, landscape: Boolean, safe: PaddingValues,
    modifier: Modifier, seek: (Int) -> Unit, toggle: () -> Unit, mute: () -> Unit, minimize: (() -> Unit)?) {
    val frame = frames.value ?: return
    var drag by remember(frame.duration) { mutableStateOf<Float?>(null) }
    val current = drag ?: (preview?.target ?: frame.position).toFloat()
    val backdrop = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(.58f), Color.Black.copy(.84f)))
    val transport: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (frame.duration > 0) SkipButton(false) { seek(frame.position - 10000) }
            IconButton(onClick = toggle) {
                Icon(painterResource(if (frame.paused) R.drawable.player_play else R.drawable.player_pause),
                    if (frame.paused) "继续" else "暂停", Modifier.size(32.dp))
            }
            if (frame.duration > 0) SkipButton(true) { seek(frame.position + 10000) }
        }
    }
    val audio: @Composable () -> Unit = {
        PlayerAudio(frame.muted, mute)
    }
    Column(modifier.fillMaxWidth().background(backdrop).padding(safe)
        .padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 10.dp)) {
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
            if (landscape) {
                if (minimize != null) TextButton(onClick = minimize) { Text("小窗", color = Color.White) }
                audio()
            }
        }
        if (!landscape) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (minimize != null) TextButton(onClick = minimize, modifier = Modifier.align(Alignment.CenterStart)) { Text("小窗", color = Color.White) }
            transport()
            Box(Modifier.align(Alignment.CenterEnd)) { audio() }
        }
    }
}

@Composable
private fun SkipButton(forward: Boolean, click: () -> Unit) {
    IconButton(onClick = click, modifier = Modifier.semantics {
        contentDescription = if (forward) "前进十秒" else "后退十秒"
    }) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(25.dp)) {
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
private fun PlayerAudio(muted: Boolean, toggle: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = toggle, modifier = modifier) {
        Icon(painterResource(if (muted) R.drawable.player_mute else R.drawable.player_volume),
            if (muted) "取消静音" else "静音")
    }
}
