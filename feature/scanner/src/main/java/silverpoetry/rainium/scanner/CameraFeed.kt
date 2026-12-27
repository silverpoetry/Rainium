package silverpoetry.rainium.scanner

import android.os.SystemClock
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.TorchState
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Composable
internal fun CameraFeed(modifier: Modifier, flash: ((() -> Unit)?) -> Unit, lit: (Boolean) -> Unit,
    streaming: (Boolean) -> Unit, failed: () -> Unit, found: (ScanResult) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val latestFound by rememberUpdatedState(found)
    val latestFailure by rememberUpdatedState(failed)
    val latestFlash by rememberUpdatedState(flash)
    val latestLit by rememberUpdatedState(lit)
    val view = remember(context) { PreviewView(context).apply {
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        scaleType = PreviewView.ScaleType.FILL_CENTER
        isSoundEffectsEnabled = false
    } }
    AndroidView(factory = { view }, modifier = modifier)

    DisposableEffect(owner, view) {
        val main = ContextCompat.getMainExecutor(context)
        val worker = Executors.newSingleThreadExecutor()
        val active = AtomicBoolean(true)
        val decoder = QrDecoder()
        val preview = Preview.Builder().build().apply { surfaceProvider = view.surfaceProvider }
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
        var last = 0L
        analysis.setAnalyzer(worker) { frame ->
            try {
                val now = SystemClock.elapsedRealtime()
                if (active.get() && now - last >= 140) {
                    last = now
                    val y = frame.planes[0]
                    if (y.pixelStride == 1) {
                        val code = decoder.frame(frame.width, frame.height, y.buffer, y.rowStride)
                        if (code != null) main.execute { if (active.compareAndSet(true, false)) latestFound(code) }
                    }
                }
            } finally { frame.close() }
        }
        val streamObserver = Observer<PreviewView.StreamState> { streaming(it == PreviewView.StreamState.STREAMING) }
        view.previewStreamState.observe(owner, streamObserver)
        val torchObserver = Observer<Int> { latestLit(it == TorchState.ON) }
        var camera: androidx.camera.core.Camera? = null
        var provider: ProcessCameraProvider? = null
        val observer = Observer<CameraState> { state ->
            if (state.error != null && active.compareAndSet(true, false)) latestFailure()
        }
        fun fail() { if (active.compareAndSet(true, false)) latestFailure() }
        try {
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                if (active.get()) try {
                    val source = future.get()
                    provider = source
                    val device = source.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                    camera = device
                    if (device.cameraInfo.hasFlashUnit()) {
                        device.cameraInfo.torchState.observe(owner, torchObserver)
                        latestFlash {
                            if (active.get()) device.cameraControl.enableTorch(device.cameraInfo.torchState.value != TorchState.ON)
                        }
                    }
                    device.cameraInfo.cameraState.observe(owner, observer)
                } catch (_: ExecutionException) {
                    fail()
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    fail()
                } catch (_: RuntimeException) { fail() }
            }, main)
        } catch (_: RuntimeException) { fail() }
        onDispose {
            active.set(false)
            view.previewStreamState.removeObserver(streamObserver)
            latestFlash(null)
            latestLit(false)
            camera?.let {
                it.cameraInfo.torchState.removeObserver(torchObserver)
                it.cameraInfo.cameraState.removeObserver(observer)
                if (it.cameraInfo.torchState.value == TorchState.ON) it.cameraControl.enableTorch(false)
            }
            analysis.clearAnalyzer()
            provider?.unbind(preview, analysis)
            worker.shutdown()
        }
    }
}
