package silverpoetry.rainium.scanner

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.hardware.camera2.params.MeteringRectangle
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.Surface

/** Serial Camera2 lifecycle. Neither binder calls nor QR decoding run on the UI looper. */
internal class ScanCamera(private val context: Context, val texture: SurfaceTexture) {
    interface Listener {
        fun preview()
        fun configured()
        fun torch(enabled: Boolean)
        fun read(code: ScanResult)
        fun error()
    }

    private val main = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("Rainium camera").apply { start() }
    private val camera = Handler(thread.looper)
    private lateinit var listener: Listener
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var output: Surface? = null
    private var reader: ImageReader? = null
    private var worker: HandlerThread? = null
    @Volatile private var closed = false
    private var opening = false
    private var released = false
    private var torch = false
    private lateinit var request: CaptureRequest.Builder
    private var active: SensorArea? = null
    private var area: SensorArea? = null
    private var af = false
    private var ae = false
    private var single = false
    private var continuous: Int? = null
    private var focusing = false
    private var canTrigger = false
    @Volatile private var desiredZoom = 1f
    var width = 0
        private set
    var height = 0
        private set
    var sensor = 0
        private set
    var hasFlash = false
        private set
    var maxZoom = 1f
        private set
    val canFocus get() = active != null && (canTrigger || ae)

    fun start(target: Listener) {
        listener = target
        camera.post { checked { open() } }
    }

    private fun checked(optional: Boolean = false, action: () -> Unit) {
        if (closed) return
        try {
            action()
        } catch (_: CameraAccessException) {
            fail()
        } catch (_: IllegalArgumentException) {
            if (!optional) fail()
        } catch (_: RuntimeException) {
            fail()
        }
    }

    private fun fail() {
        if (!closed) main.post { listener.error() }
    }

    @SuppressLint("MissingPermission")
    private fun open() {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val (id, info) = manager.cameraIdList.asSequence().map { it to manager.getCameraCharacteristics(it) }
            .firstOrNull { it.second[CameraCharacteristics.LENS_FACING] == CameraCharacteristics.LENS_FACING_BACK }
            ?: return fail()
        val config = info[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP] ?: return fail()
        val outputs = config.getOutputSizes(SurfaceTexture::class.java).toSet()
        val size = config.getOutputSizes(ImageFormat.YUV_420_888)
            .filter { it in outputs && it.width <= 1920 && it.height <= 1080 }
            .minByOrNull { kotlin.math.abs(1280 - it.width) + kotlin.math.abs(720 - it.height) } ?: return fail()
        width = size.width
        height = size.height
        sensor = info[CameraCharacteristics.SENSOR_ORIENTATION] ?: 0
        hasFlash = info[CameraCharacteristics.FLASH_INFO_AVAILABLE] == true
        active = info[CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE]?.let {
            SensorArea(it.left, it.top, it.width(), it.height())
        }
        area = active
        if (active != null) maxZoom = (info[CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM] ?: 1f).coerceIn(1f, 8f)
        af = (info[CameraCharacteristics.CONTROL_MAX_REGIONS_AF] ?: 0) > 0
        ae = (info[CameraCharacteristics.CONTROL_MAX_REGIONS_AE] ?: 0) > 0
        val modes = info[CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES] ?: intArrayOf()
        // Continuous video favors gradual lens motion over repeated still-picture hunts.
        continuous = listOf(CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO,
            CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE).firstOrNull { it in modes }
        single = CaptureRequest.CONTROL_AF_MODE_AUTO in modes
        canTrigger = single || continuous != null
        if (closed) return
        texture.setDefaultBufferSize(width, height)
        main.post { listener.preview() }
        val surface = Surface(texture).also { output = it }
        val analysis = ImageReader.newInstance(width, height, ImageFormat.YUV_420_888, 2).also { reader = it }
        if (closed) return
        manager.openCamera(id, object : CameraDevice.StateCallback() {
            override fun onOpened(value: CameraDevice) {
                opening = false
                if (closed) {
                    value.close()
                    // close() may already have run while waiting for this callback.
                    if (released) thread.quitSafely()
                    return
                }
                device = value
                checked { configure(value, surface, analysis) }
            }
            override fun onDisconnected(value: CameraDevice) = unavailable(value)
            override fun onError(value: CameraDevice, error: Int) = unavailable(value)
            private fun unavailable(value: CameraDevice) {
                opening = false
                value.close()
                if (released) thread.quitSafely() else fail()
            }
        }, camera)
        opening = true
    }

    @Suppress("DEPRECATION")
    private fun configure(device: CameraDevice, preview: Surface, analysis: ImageReader) {
        val decoderThread = HandlerThread("Rainium QR").apply { start() }.also { worker = it }
        val decoder = QrDecoder()
        var last = 0L
        analysis.setOnImageAvailableListener({ source ->
            source.acquireLatestImage()?.use { image ->
                val now = SystemClock.elapsedRealtime()
                if (closed || now - last < 140) return@use
                last = now
                val y = image.planes[0]
                val code = decoder.frame(image.width, image.height, y.buffer, y.rowStride) ?: return@use
                main.post { listener.read(code) }
            }
        }, Handler(decoderThread.looper))
        request = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
            addTarget(preview)
            addTarget(analysis.surface)
            continuous?.let { set(CaptureRequest.CONTROL_AF_MODE, it) }
        }
        device.createCaptureSession(listOf(preview, analysis.surface), object : CameraCaptureSession.StateCallback() {
            override fun onConfigureFailed(value: CameraCaptureSession) { value.close(); fail() }
            override fun onConfigured(value: CameraCaptureSession) {
                if (closed) return value.close()
                session = value
                checked {
                    repeatPreview()
                    main.post { listener.configured() }
                }
            }
        }, camera)
    }

    private fun repeatPreview() {
        session?.setRepeatingRequest(request.build(), null, camera)
    }

    fun toggleFlash() {
        camera.post {
            checked {
                torch = !torch
                request.set(CaptureRequest.FLASH_MODE, if (torch) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF)
                repeatPreview()
                val on = torch
                main.post { listener.torch(on) }
            }
        }
    }

    // Keep only the latest pinch value. Do not restart the session or issue a focus trigger per frame.
    private val pendingCrop = java.util.concurrent.atomic.AtomicBoolean()
    private val updateCrop = Runnable {
        pendingCrop.set(false)
        checked(optional = true) {
            val crop = active?.crop(desiredZoom) ?: return@checked
            if (area == crop) return@checked
            if (focusing) clearFocus()
            request.set(CaptureRequest.SCALER_CROP_REGION, Rect(crop.left, crop.top,
                crop.left + crop.width, crop.top + crop.height))
            repeatPreview()
            area = crop
        }
    }

    fun zoom(value: Float) {
        desiredZoom = value
        if (pendingCrop.compareAndSet(false, true)) camera.postDelayed(updateCrop, 25L)
    }

    private fun trigger(mode: Int) {
        request.set(CaptureRequest.CONTROL_AF_TRIGGER, mode)
        try { session?.capture(request.build(), null, camera) }
        finally { request.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_IDLE) }
    }

    private val resumeFocus = Runnable {
        checked(optional = true) {
            clearFocus()
            repeatPreview()
        }
    }

    private fun clearFocus() {
        camera.removeCallbacks(resumeFocus)
        if (canTrigger) trigger(CaptureRequest.CONTROL_AF_TRIGGER_CANCEL)
        if (ae) request.set(CaptureRequest.CONTROL_AE_REGIONS, null)
        if (af) request.set(CaptureRequest.CONTROL_AF_REGIONS, null)
        if (canTrigger) request.set(CaptureRequest.CONTROL_AF_MODE, continuous ?: CaptureRequest.CONTROL_AF_MODE_AUTO)
        focusing = false
    }

    fun focus(x: Float, y: Float, viewWidth: Int, viewHeight: Int, rotation: Int) {
        if (viewWidth <= 0 || viewHeight <= 0) return
        camera.post {
            checked(optional = true) {
                val spot = area?.meter(x, y, viewWidth, viewHeight, width, height,
                    (sensor - rotation * 90 + 360) % 360) ?: return@checked
                val region = arrayOf(MeteringRectangle(spot.left, spot.top, spot.width, spot.height,
                    MeteringRectangle.METERING_WEIGHT_MAX))
                if (focusing) clearFocus()
                focusing = true
                camera.postDelayed(resumeFocus, 3000L)
                if (ae) request.set(CaptureRequest.CONTROL_AE_REGIONS, region)
                if (af) request.set(CaptureRequest.CONTROL_AF_REGIONS, region)
                if (single) request.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_AUTO)
                repeatPreview()
                if (canTrigger) trigger(CaptureRequest.CONTROL_AF_TRIGGER_START)
            }
        }
    }

    fun close() {
        closed = true
        camera.post {
            camera.removeCallbacks(resumeFocus)
            camera.removeCallbacks(updateCrop)
            session?.close()
            device?.close()
            output?.release()
            val queue = worker
            if (queue == null) reader?.close() else {
                reader?.setOnImageAvailableListener(null, null)
                Handler(queue.looper).post { reader?.close() }
                queue.quitSafely()
            }
            released = true
            if (!opening) thread.quitSafely()
        }
    }
}
