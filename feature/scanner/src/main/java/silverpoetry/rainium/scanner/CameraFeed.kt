package silverpoetry.rainium.scanner

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.hardware.display.DisplayManager
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView

/** The scanner owns one camera session only while the host is resumed and visible. */
@Composable
internal fun CameraFeed(modifier: Modifier, flash: ((() -> Unit)?) -> Unit, lit: (Boolean) -> Unit,
    streaming: (Boolean) -> Unit, failed: () -> Unit, found: (ScanResult) -> Unit) {
    val context = LocalContext.current
    val view = remember(context) { TextureView(context) }
    val onRead by rememberUpdatedState(found)
    val onError by rememberUpdatedState(failed)
    AndroidView(factory = { view }, modifier = modifier)
    DisposableEffect(view) {
        val feed = PreviewFeed(view, flash, lit, streaming, { onError() }, { onRead(it) })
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
    val view: TextureView, val flash: ((() -> Unit)?) -> Unit, val lit: (Boolean) -> Unit,
    val streaming: (Boolean) -> Unit, val failed: () -> Unit, val found: (ScanResult) -> Unit,
) : TextureView.SurfaceTextureListener, DisplayManager.DisplayListener {
    private val main = Handler(Looper.getMainLooper())
    private var current: Capture? = null

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        stop()
        val capture = Capture()
        current = capture
        capture.checked { capture.open(texture) }
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
        current?.transform()
    }

    override fun onDisplayAdded(displayId: Int) = Unit
    override fun onDisplayRemoved(displayId: Int) = Unit

    override fun onDisplayChanged(displayId: Int) {
        if (view.display?.displayId == displayId) current?.transform()
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {
        val owner = current ?: return
        if (!owner.ready) {
            owner.ready = true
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
        flash(null)
        lit(false)
        streaming(false)
    }

    // Session callbacks run on the main looper. Only the latest luminance
    // plane goes to the decoder thread. No frames are retained on disk.
    private inner class Capture {
        private var device: CameraDevice? = null
        private var session: CameraCaptureSession? = null
        private var output: Surface? = null
        private var reader: ImageReader? = null
        private var worker: HandlerThread? = null
        private val decoder = QrDecoder()
        private var last = 0L
        private var torch = false
        private var width = 0
        private var height = 0
        private var sensor = 0
        var ready = false

        fun checked(action: () -> Unit) {
            if (current !== this) return
            try {
                action()
            } catch (_: CameraAccessException) {
                fail()
            } catch (_: RuntimeException) {
                fail()
            }
        }

        private fun fail() {
            if (current !== this) return
            stop()
            failed()
        }

        fun transform() {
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

        @SuppressLint("MissingPermission")
        fun open(texture: SurfaceTexture) {
            val manager = view.context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = manager.cameraIdList.firstOrNull {
                manager.getCameraCharacteristics(it)[CameraCharacteristics.LENS_FACING] == CameraCharacteristics.LENS_FACING_BACK
            } ?: return fail()
            val info = manager.getCameraCharacteristics(id)
            val config = info[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP] ?: return fail()
            val outputs = config.getOutputSizes(SurfaceTexture::class.java).toSet()
            val size = config.getOutputSizes(ImageFormat.YUV_420_888)
                .filter { it in outputs && it.width <= 1920 && it.height <= 1080 }
                .minByOrNull { kotlin.math.abs(1280 - it.width) + kotlin.math.abs(720 - it.height) } ?: return fail()
            width = size.width
            height = size.height
            sensor = info[CameraCharacteristics.SENSOR_ORIENTATION] ?: 0
            texture.setDefaultBufferSize(width, height)
            transform()
            val surface = Surface(texture).also { output = it }
            val analysis = ImageReader.newInstance(width, height, ImageFormat.YUV_420_888, 2).also { reader = it }
            val thread = HandlerThread("Rainium QR").apply { start() }.also { worker = it }
            analysis.setOnImageAvailableListener({ source ->
                try {
                    source.acquireLatestImage()?.use { image ->
                        val now = SystemClock.elapsedRealtime()
                        if (now - last < 140) return@use
                        last = now
                        val y = image.planes[0]
                        val code = decoder.frame(image.width, image.height, y.buffer, y.rowStride) ?: return@use
                        main.post { if (current === this) found(code) }
                    }
                } catch (_: IllegalStateException) {
                    // Reader is being closed after a surface change.
                }
            }, Handler(thread.looper))
            manager.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    if (current !== this@Capture) return camera.close()
                    device = camera
                    checked { configure(camera, info, surface, analysis.surface) }
                }
                override fun onDisconnected(camera: CameraDevice) { camera.close(); fail() }
                override fun onError(camera: CameraDevice, error: Int) { camera.close(); fail() }
            }, main)
        }

        @Suppress("DEPRECATION")
        private fun configure(camera: CameraDevice, info: CameraCharacteristics, preview: Surface, analysis: Surface) {
            val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(preview)
                addTarget(analysis)
                if (info[CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES]?.contains(CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE) == true) {
                    set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                }
            }
            camera.createCaptureSession(listOf(preview, analysis), object : CameraCaptureSession.StateCallback() {
                override fun onConfigureFailed(value: CameraCaptureSession) { value.close(); fail() }
                override fun onConfigured(value: CameraCaptureSession) {
                    if (current !== this@Capture) return value.close()
                    session = value
                    checked {
                        value.setRepeatingRequest(request.build(), null, main)
                        if (info[CameraCharacteristics.FLASH_INFO_AVAILABLE] == true) flash {
                            checked {
                                torch = !torch
                                request.set(CaptureRequest.FLASH_MODE, if (torch) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF)
                                value.setRepeatingRequest(request.build(), null, main)
                                lit(torch)
                            }
                        }
                    }
                }
            }, main)
        }

        fun close() {
            session?.close()
            device?.close()
            output?.release()
            val queue = worker
            if (queue == null) reader?.close() else {
                reader?.setOnImageAvailableListener(null, null)
                Handler(queue.looper).post { reader?.close() }
                queue.quitSafely()
            }
        }
    }
}
