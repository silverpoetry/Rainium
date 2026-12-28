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

/** Chrome media stays with its document. Rainium owns a separate, opaque presentation. */
@Composable
internal fun DocumentPlayerOverlay(player: VideoPresentation, options: BrowserPreferences, title: String,
    regular: Boolean, window: android.view.Window?, origin: String?,
    bindController: WindowMedia?, leave: () -> Unit) {
    val frames = remember(player) { mutableStateOf<PlayerFrame?>(null) }
    val context = LocalContext.current
    val chrome = remember { PlayerChrome() }
    val systemGestureInsets = rememberPlayerGestureInsets()
    var locked by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(PictureMode.FIT) }
    var fixedWide by remember { mutableStateOf<Boolean?>(null) }
    var settings by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<SeekPreview?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }
    val brightness = rememberPlayerBrightness(window)
    val onLeave by rememberUpdatedState(leave)
    val playback = remember(player) { DocumentPlayback(context.applicationContext, player, { frames.value = it }) { onLeave() } }
    val current = remember(frames) { frames.presentation() }.value
    val playing = current?.paused == false
    val picture = remember(current?.width, current?.height, mode) {
        current?.takeIf { it.width > 0 && it.height > 0 }?.let { Picture(it.width, it.height, mode) }
    }
    val pip = rememberPictureInPicture(regular, playing && !settings && options[Option.AUTO_PIP], picture)
    val auto = remember(player) { options[Option.AUTO_WIDE] } && current != null && current.width > current.height
    val label = remember(title, origin) { mediaLabel(null, title, origin) }
    if (regular && bindController != null && current != null) {
        SystemPlayback(playback, frames, rememberMediaCard(label, origin, null, options), bindController)
    }
    PlayerOrientation(fixedWide ?: true.takeIf { auto })
    chrome.AutoHide((current?.paused == false || locked) && !settings)
    fun exit() = playback.close()
    BackHandler {
        when {
            settings -> settings = false
            locked -> locked = false
            else -> exit()
        }
    }
    DisposableEffect(player) { onDispose { player.close() } }
    LaunchedEffect(playback) {
        var op = Operation.OPEN
        var missedStatus = false
        while (true) {
            val success = withTimeoutOrNull(2200L) {
                suspendCancellableCoroutine { pending ->
                    playback.command(op) { if (pending.isActive) pending.resume(it) }
                }
            }
            // A busy renderer may miss a single status poll. Never replay OPEN
            // or a user command, and do not keep an invalid document alive.
            if (success == null && op == Operation.STATUS && !missedStatus) {
                missedStatus = true
                continue
            }
            missedStatus = false
            if (success != true) {
                if (op == Operation.OPEN)
                    Toast.makeText(context, "无法展开视频，已返回网页", Toast.LENGTH_SHORT).show()
                exit()
                break
            }
            op = Operation.STATUS
            delay(if (chrome.visible && frames.value?.paused == false) 400 else 1100)
        }
    }
    MaterialTheme(colorScheme = darkColorScheme()) {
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
                val wide = maxWidth > maxHeight
                val safe = WindowInsets.displayCutout.asPaddingValues()
                if (locked && !pip.hideControls) {
                    Box(Modifier.matchParentSize().pointerInput(chrome) {
                        detectTapGestures { chrome.toggle() }
                    })
                } else if (current != null && !pip.hideControls) {
                    Box(Modifier.matchParentSize().playerGestures(playback, { frames.value },
                        brightness, chrome, options, { feedback = it }, { preview = it }, systemGestureInsets))
                }
                val rate = current?.speed?.toString()?.removeSuffix(".0")?.plus("×")
                val hint = feedback ?: preview?.let { timestamp(it.target) + " / " + timestamp(current?.duration ?: 0) }
                    ?: rate?.takeIf { current.boosted }?.let { it + "  松手恢复" }
                if (hint != null && !pip.hideControls) Box(Modifier.align(Alignment.Center)) { GestureHint(hint) }
                if (!pip.hideControls && hint == null && (current == null || current.waiting)) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center).size(36.dp), color = Color.White)
                }
                if (!pip.hideControls && locked && chrome.visible) {
                    FilledTonalButton({ locked = false }, Modifier.align(Alignment.TopCenter).padding(16.dp)) { Text("解锁") }
                }
                if (!pip.hideControls && !locked && chrome.visible) {
                    PlayerHeader(safe, rate, mode,
                        if (wide) "竖屏" else "横屏", label.takeIf { maxWidth > 500.dp },
                        { settings = true }, ::exit, { locked = true }, {
                            mode = mode.next()
                        }, { playback.command(Operation.SPEED) }, { fixedWide = !wide }, pip.enter)
                    if (current != null) {
                        PlaybackBar(frames, preview, wide && maxWidth >= 540.dp, safe,
                            Modifier.align(Alignment.BottomCenter), playback::seek,
                            { playback.command(Operation.TOGGLE) }, { playback.command(Operation.MUTE) }, null)
                    }
                }
                if (settings && !pip.hideControls) PlayerSettings(options, { settings = false }, safe, document = true)
            }
        }
    }
}
