package silverpoetry.rainium.scanner

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView

internal class CameraControls(
    val maxZoom: Float,
    val flash: (() -> Unit)?,
    val focus: ((Offset) -> Unit)?,
    private val setZoom: (Float) -> Unit,
) {
    var zoom by mutableFloatStateOf(1f)
        private set

    fun zoomTo(factor: Float) {
        val next = factor.coerceIn(1f, maxZoom)
        if (next != zoom && next.isFinite()) {
            zoom = next
            setZoom(next)
        }
    }
}

/** All interaction coordinates are relative to the preview, not the inset QR frame. */
@Composable
internal fun CameraFeed(modifier: Modifier, controls: CameraControls?, bind: (CameraControls?) -> Unit,
    lit: (Boolean) -> Unit, streaming: (Boolean) -> Unit, failed: () -> Unit, found: (ScanResult) -> Unit) {
    val context = LocalContext.current
    val view = remember(context) { TextureView(context).also { it.isSoundEffectsEnabled = false } }
    val onRead by rememberUpdatedState(found)
    val onError by rememberUpdatedState(failed)
    Box(modifier) {
        AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
        if (controls != null) {
            var target by remember(controls) { mutableStateOf<Offset?>(null) }
            Box(Modifier.fillMaxSize().pointerInput(controls) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    var tap = true
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.size > 1) {
                            tap = false
                            target = null
                            controls.zoomTo(controls.zoom * event.calculateZoom())
                        }
                        for (change in event.changes) {
                            if (change.isConsumed || (change.position - down.position).getDistance() > viewConfiguration.touchSlop) tap = false
                            change.consume()
                        }
                    } while (event.changes.any { it.pressed })
                    if (tap) controls.focus?.let { focus ->
                        focus(down.position)
                        target = down.position
                    }
                }
            })
            target?.let { spot ->
                LaunchedEffect(spot) { kotlinx.coroutines.delay(900); target = null }
                FocusRing(spot)
            }
        }
    }
    DisposableEffect(view) {
        val feed = PreviewFeed(view, bind, lit, streaming, { onError() }, { onRead(it) })
        view.surfaceTextureListener = feed
        val displays = context.getSystemService(DisplayManager::class.java)
        displays?.registerDisplayListener(feed, Handler(Looper.getMainLooper()))
        view.surfaceTexture?.let { feed.onSurfaceTextureAvailable(it, view.width, view.height) }
        onDispose {
            displays?.unregisterDisplayListener(feed)
            view.surfaceTextureListener = null
            feed.stop()
        }
    }
}

private class PreviewFeed(
    val view: TextureView, val bind: (CameraControls?) -> Unit, val lit: (Boolean) -> Unit,
    val streaming: (Boolean) -> Unit, val failed: () -> Unit, val found: (ScanResult) -> Unit,
) : TextureView.SurfaceTextureListener, DisplayManager.DisplayListener {
    private var current: ScanCamera? = null
    private var ready = false

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        if (texture === current?.texture) return
        stop()
        val camera = ScanCamera(view.context.applicationContext, texture)
        current = camera
        camera.start(object : ScanCamera.Listener {
            override fun preview() { if (current === camera) transform() }
            override fun configured() {
                if (current !== camera) return
                val focus: ((Offset) -> Unit)? = if (!camera.canFocus) null else { point ->
                    camera.focus(point.x, point.y, view.width, view.height, view.display?.rotation ?: 0)
                }
                bind(CameraControls(camera.maxZoom, if (camera.hasFlash) camera::toggleFlash else null, focus, camera::zoom))
            }
            override fun torch(enabled: Boolean) { if (current === camera) lit(enabled) }
            override fun read(code: ScanResult) { if (current === camera) found(code) }
            override fun error() {
                if (current !== camera) return
                stop()
                failed()
            }
        })
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = transform()
    override fun onDisplayAdded(displayId: Int) = Unit
    override fun onDisplayRemoved(displayId: Int) = Unit
    override fun onDisplayChanged(displayId: Int) { if (view.display?.displayId == displayId) transform() }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {
        if (current?.texture === texture && !ready) {
            ready = true
            streaming(true)
        }
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        stop()
        return true
    }

    fun stop() {
        val owner = current ?: return
        current = null
        owner.close()
        ready = false
        bind(null)
        lit(false)
        streaming(false)
    }

    private fun transform() {
        val camera = current ?: return
        val width = camera.width
        val height = camera.height
        val sensor = camera.sensor
        val viewWidth = view.width.toFloat()
        val viewHeight = view.height.toFloat()
        val displayRotation = view.display?.rotation ?: return
        if (viewWidth <= 0f || viewHeight <= 0f || width <= 0 || height <= 0) return

        // The camera Surface already applies sensor orientation in TextureView.
        // Undo its stretch using the oriented dimensions, then compensate for display rotation.
        val sensorSwapsAxes = sensor % 180 != 0
        val previewWidth = if (sensorSwapsAxes) height else width
        val previewHeight = if (sensorSwapsAxes) width else height
        val displaySwapsAxes = displayRotation == Surface.ROTATION_90 || displayRotation == Surface.ROTATION_270
        val rotatedWidth = if (displaySwapsAxes) previewHeight else previewWidth
        val rotatedHeight = if (displaySwapsAxes) previewWidth else previewHeight
        val cropScale = maxOf(viewWidth / rotatedWidth, viewHeight / rotatedHeight)
        val centerX = viewWidth / 2f
        val centerY = viewHeight / 2f
        view.setTransform(Matrix().apply {
            setScale(previewWidth * cropScale / viewWidth, previewHeight * cropScale / viewHeight, centerX, centerY)
            postRotate(-90f * displayRotation, centerX, centerY)
        })
    }
}
