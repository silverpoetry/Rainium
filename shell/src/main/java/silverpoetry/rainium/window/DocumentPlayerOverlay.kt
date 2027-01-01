package silverpoetry.rainium.window

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import silverpoetry.rainium.player.DocumentPlayback
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.viewinterop.AndroidView
import silverpoetry.rainium.platform.VideoPresentation
import silverpoetry.rainium.browser.DocumentPlayer.Operation
import silverpoetry.rainium.player.PlayerFrame
import silverpoetry.rainium.design.LocalGlassSource

/** Chrome media stays with its document. Rainium owns a separate, opaque presentation. */
@Composable
internal fun DocumentPlayerOverlay(player: VideoPresentation, options: BrowserPreferences, title: String,
    regular: Boolean, window: android.view.Window?, origin: String?,
    leave: () -> Unit) {
    val frames = remember(player) { mutableStateOf<PlayerFrame?>(null) }
    val context = LocalContext.current
    val chrome = remember { PlayerChrome() }
    val systemGestureInsets = rememberPlayerGestureInsets()
    var locked by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(PictureMode.FIT) }
    var panel by remember(player) { mutableStateOf<PlayerPanel?>(null) }
    val settings = panel != null
    var preview by remember { mutableStateOf<SeekPreview?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }
    val brightness = rememberPlayerBrightness(window)
    val onLeave by rememberUpdatedState(leave)
    val playback = remember(player) { DocumentPlayback(context.applicationContext, player, { frames.value = it }) { onLeave() } }
    val timer = rememberPauseTimer(playback, regular)
    val current = remember(frames) { frames.presentation() }.value
    val playing = current?.paused == false
    val picture = remember(current?.width, current?.height, mode) {
        current?.takeIf { it.width > 0 && it.height > 0 }?.let { Picture(it.width, it.height, mode) }
    }
    val pip = rememberPictureInPicture(regular, playing && !settings && options[Option.AUTO_PIP], picture)
    val auto = remember(player) { options[Option.AUTO_WIDE] } && current != null && current.width > current.height
    val label = remember(title, origin) { mediaLabel(null, title, origin) }
    // The original WebContents and Chromium media session retain the decoder.
    PlayerOrientation(true.takeIf { auto })
    chrome.AutoHide((current?.paused == false || locked) && !settings)
    fun exit() = playback.close()
    BackHandler(enabled = !settings) {
        when {
            locked -> locked = false
            else -> exit()
        }
    }
    DisposableEffect(player) { onDispose { player.close() } }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Suspending WebContents alone can freeze the clock while its media session
    // still advertises PLAYING. Pause the selected element before it goes idle.
    if (!regular || !options[Option.BACKGROUND]) {
        DisposableEffect(playback, lifecycle) {
            val stop = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP) playback.setPlaying(false)
            }
            lifecycle.addObserver(stop)
            onDispose { lifecycle.removeObserver(stop) }
        }
    }
    LaunchedEffect(playback, lifecycle) {
        suspend fun request(op: Operation) = withTimeoutOrNull(2200L) {
            suspendCancellableCoroutine { pending ->
                playback.command(op) { if (pending.isActive) pending.resume(it) }
            }
        }
        if (request(Operation.OPEN) != true) {
            Toast.makeText(context, "无法展开视频，已返回网页", Toast.LENGTH_SHORT).show()
            exit()
            return@LaunchedEffect
        }
        // A stopped window cannot sample the presentation. Keep the same
        // decoder and rebind its surface once on each visible interval.
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var missed = false
            while (true) {
                if (request(Operation.STATUS) != true) {
                    if (missed) {
                        exit()
                        return@repeatOnLifecycle
                    }
                    missed = true
                } else missed = false
                delay(if (missed || chrome.visible && frames.value?.paused == false) 400 else 1100)
            }
        }
    }
    key(player) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).clipToBounds()
                .then(pip.viewport).pointerInput(chrome) { chrome.observe(this) }) {
                val bounds = picture ?: Picture(16, 9, PictureMode.FIT)
                AndroidView(factory = { player.output },
                    modifier = Modifier.align(Alignment.Center).pictureBounds(bounds).graphicsLayer {
                        val (x, y) = bounds.cropScale(size.width.toInt(), size.height.toInt())
                        scaleX = x
                        scaleY = y
                    },
                    update = { it.keepScreenOn = playing && options[Option.SCREEN_ON] })
                val safe = WindowInsets.displayCutout.asPaddingValues()
                if (locked && !pip.hideControls) {
                    Box(Modifier.matchParentSize().pointerInput(chrome) {
                        detectTapGestures { chrome.toggle() }
                    })
                } else if (current != null && !pip.hideControls) {
                    Box(Modifier.matchParentSize().playerGestures(playback, { frames.value },
                        brightness, chrome, options, { feedback = it }, { preview = it }, systemGestureInsets))
                }
                val hint = playbackHint(feedback, preview, current?.speed?.takeIf { current.boosted })
                if (!pip.hideControls && hint == null && (current == null || current.waiting)) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center).size(36.dp), color = Color.White)
                }
                val controls = !locked && !settings && hint == null && (chrome.visible || !playing)
                val showLock = locked && chrome.visible
                val source = if (playbackBackdropEnabled(options, pip.hideControls,
                        controls || preview != null || hint != null || showLock, panel) && current != null) {
                    documentBackdrop(player, bounds, frames, constraints.maxWidth, constraints.maxHeight)
                } else null
                if (!pip.hideControls) CompositionLocalProvider(LocalGlassSource provides source) {
                    if (showLock) ScreenLock(locked = true, safe) { locked = false }
                    PlaybackControls(frames, current, controls,
                        safe, label, preview, hint, options, timer, panel, { panel = it }, mode, { mode = it }, ::exit,
                        { locked = true }, pip.enter, null, playback::speed, playback::seek,
                        { playback.command(Operation.TOGGLE) }, { playback.command(Operation.MUTE) })
                }
            }
        }
    }
}
