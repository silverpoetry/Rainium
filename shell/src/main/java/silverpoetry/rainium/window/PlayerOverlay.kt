package silverpoetry.rainium.window

import android.graphics.SurfaceTexture
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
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
import silverpoetry.rainium.design.*

@Composable
internal fun PlayerOverlay(lease: VideoHandoff, window: android.view.Window?,
    bindController: WindowMedia?, options: BrowserPreferences,
    pageTitle: String, origin: String?, minimized: Boolean, minimize: (Boolean) -> Unit,
    usePageDecoder: () -> Boolean, dismiss: () -> Unit) {
    val context = LocalContext.current
    var playback by remember { mutableStateOf<NativePlayback?>(null) }
    val frames = remember(lease) { mutableStateOf<PlayerFrame?>(null) }
    val frame = remember(frames) { frames.presentation() }.value
    val output = remember { arrayOfNulls<android.view.Surface>(1) }
    var panel by remember(lease) { mutableStateOf<PlayerPanel?>(null) }
    val settings = panel != null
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
    val timer = rememberPauseTimer(playback, bindController != null)
    val brightness = rememberPlayerBrightness(window)
    val systemGestureInsets = rememberPlayerGestureInsets()
    var feedback by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<SeekPreview?>(null) }
    var disposed by remember { mutableStateOf(false) }
    val chrome = remember(lease, minimized) { PlayerChrome() }
    val automaticWide = remember { options[Option.AUTO_WIDE] }
    var mode by remember(lease) { mutableStateOf(PictureMode.FIT) }
    var locked by remember(lease) { mutableStateOf(false) }
    fun unlock() {
        locked = false
        if (!chrome.visible) chrome.toggle()
    }
    val playing = frame?.paused == false
    chrome.AutoHide((minimized || playing || locked) && !settings)
    val picture = remember(frame?.width, frame?.height, mode) {
        Picture(frame?.width?.takeIf { it > 0 } ?: 16, frame?.height?.takeIf { it > 0 } ?: 9, mode)
    }
    val pip = rememberPictureInPicture(bindController != null, playing && !settings && options[Option.AUTO_PIP],
        picture.takeIf { frame != null })
    val compact = minimized && !pip.active
    val hint = playbackHint(feedback, preview, frame?.speed?.takeIf { frame.boosted })
    val controls = !compact && !pip.hideControls && !locked && !settings && hint == null &&
        (chrome.visible || !playing)
    val automatic = automaticWide && frame?.let { it.width > it.height && it.height > 0 } == true
    PlayerOrientation(if (minimized) null else true.takeIf { automatic })
    var shift by remember(lease) { mutableStateOf(Offset.Zero) }
    fun exit() {
        val active = playback
        if (active == null) dismiss() else active.close()
    }
    BackHandler(enabled = !minimized && !settings) { if (locked) unlock() else exit() }
    DisposableEffect(lease) {
        onDispose {
            disposed = true
            playback?.close() ?: lease.release(null, true)
            output[0]?.release()
            output[0] = null
        }
    }
    key(lease) {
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
                    detectDragGestures(onDragStart = { chrome.hide() }) { change, delta ->
                        change.consume()
                        shift = fit(fit(shift) + delta)
                    }
                }
            } else Modifier.fillMaxSize()
            Surface(viewport, shape = androidx.compose.foundation.shape.RoundedCornerShape(if (compact) 18.dp else 0.dp),
                shadowElevation = if (compact) 6.dp else 0.dp, color = Color.Black, contentColor = Color.White) {
                BoxWithConstraints(Modifier.fillMaxSize()) playerBox@ {
                    val showLock = locked && chrome.visible
                    val source = if (playbackBackdropEnabled(options, compact || pip.hideControls,
                            controls || preview != null || hint != null || showLock, panel)) rememberGlassSource() else null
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
                        // Include the black bars in the same source as the video. A transparent
                        // gap here gives the lens a hard alpha edge on wide screens.
                        // TextureView can swap buffers after a resume without invalidating
                        // the recorded Compose layer. Observe only in draw, never recompose controls.
                        val textureFrame = remember { mutableIntStateOf(0) }
                        val sampling by rememberUpdatedState(source != null)
                        val backdrop = if (source == null) Modifier else Modifier.glassSource(source)
                            .drawWithContent {
                                textureFrame.intValue
                                drawContent()
                            }.background(Color.Black)
                        Box(Modifier.fillMaxSize().then(pip.viewport).then(backdrop), contentAlignment = Alignment.Center) {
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
                                                    // Fragmented files may decode in Blink but have no
                                                    // seek map for the independent player. Keep playback
                                                    // on that same element if the handoff never started.
                                                    if (failed && frames.value == null && usePageDecoder()) return@NativePlayback
                                                    if (failed) Toast.makeText(context, "无法使用播放器，已返回网页", Toast.LENGTH_SHORT).show()
                                                    dismiss()
                                                }
                                            }
                                            playback = player
                                            player.start(surface)
                                        }

                                        override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit
                                        override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {
                                            if (sampling && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                                                textureFrame.intValue++
                                            }
                                        }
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
                            } else if (current != null && !pip.hideControls && compact) {
                                Box(Modifier.fillMaxSize().pointerInput(playback) {
                                    detectTapGestures(onTap = { chrome.toggle() }, onDoubleTap = { playback?.toggle() })
                                })
                            } else if (current != null && !pip.hideControls) {
                                Box(Modifier.fillMaxSize().playerGestures(checkNotNull(playback), { frames.value },
                                    brightness, chrome, options, { feedback = it }, { preview = it }, systemGestureInsets))
                            }
                        }
                        val current = frame
                        if (compact && !pip.hideControls) androidx.compose.animation.AnimatedVisibility(
                            visible = chrome.visible, enter = fadeIn(tween(130)), exit = fadeOut(tween(170)),
                        ) {
                            Box(Modifier.fillMaxSize()) {
                                Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(.75f), Color.Transparent))),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { minimize(false) }) { Icon(painterResource(R.drawable.player_open), "返回全屏") }
                                    Spacer(Modifier.weight(1f))
                                    IconButton(onClick = ::exit) { Icon(painterResource(R.drawable.ic_close), "关闭小窗") }
                                }
                                if (current != null) {
                                    PlayerAudio(current.muted, { playback?.mute() }, Modifier.align(Alignment.BottomEnd)
                                        .padding(end = 4.dp, bottom = 5.dp).background(Color.Black.copy(.45f), CircleShape))
                                    IconButton(onClick = { playback?.toggle() }, modifier = Modifier.align(Alignment.Center)
                                        .background(Color.Black.copy(.45f), CircleShape)) {
                                        PlayPauseGlyph(current.paused)
                                    }
                                    if (current.duration > 0) LinearProgressIndicator(progress = { (frames.value?.position ?: 0).toFloat() / current.duration.coerceAtLeast(1) },
                                        modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter).height(3.dp),
                                        color = Color.White, trackColor = Color.White.copy(.25f))
                                }
                            }
                        }
                        if (current == null && !pip.hideControls) {
                            CircularProgressIndicator(Modifier.align(Alignment.Center).size(36.dp), color = Color.White)
                        }
                        if (!compact && !pip.hideControls) {
                            CompositionLocalProvider(LocalGlassSource provides source) {
                                if (showLock) ScreenLock(locked = true, safe, ::unlock)
                                this@playerBox.PlaybackControls(frames, current, controls, safe, title, preview, hint, options, timer, panel,
                                    { panel = it }, mode, { mode = it }, ::exit, { locked = true }, pip.enter,
                                    { minimize(true) }, { playback?.speed(it) }, { playback?.seek(it) },
                                    { playback?.toggle() }, { playback?.mute() })
                            }
                        }
                    }
                }
            }
        }
    }
}
