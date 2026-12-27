package silverpoetry.rainium.scanner

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import silverpoetry.rainium.browser.NavigationPolicy
import java.nio.ByteBuffer

/** The raw payload stays local. Never interpret app intents, Wi-Fi commands or credentials. */
data class ScanResult(val text: String) {
    private val address = text.takeIf { value ->
        value.length <= 4096 && value.none { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }
    }?.let(NavigationPolicy.WEB::resolve)
    val destination = address?.value
    val authority = address?.let { if (it.secure) it.authority else "http://" + it.authority }
}

internal class QrDecoder {
    private val reader = QRCodeReader()
    private var gray = ByteArray(0)

    fun pixels(width: Int, height: Int, pixels: IntArray): ScanResult? =
        decode(RGBLuminanceSource(width, height, pixels), true)

    /** Read only the Y plane. Camera buffers may have padding and a nonzero starting position. */
    fun frame(width: Int, height: Int, plane: ByteBuffer, stride: Int): ScanResult? {
        if (width !in 1..4096 || height !in 1..4096 || stride < width ||
            (height - 1L) * stride + width > plane.remaining()) return null
        if (gray.size < width * height) gray = ByteArray(width * height)
        val data = plane.duplicate()
        val base = data.position()
        for (row in 0 until height) {
            data.position(base + row * stride)
            data.get(gray, row * width, width)
        }
        return decode(PlanarYUVLuminanceSource(gray, width, height, 0, 0, width, height, false), false)
    }

    private fun decode(source: LuminanceSource, thorough: Boolean): ScanResult? {
        val hints = if (thorough) mapOf(DecodeHintType.TRY_HARDER to true) else emptyMap()
        for (inverted in listOf(false, true)) {
            try {
                val bitmap = BinaryBitmap(HybridBinarizer(if (inverted) source.invert() else source))
                return reader.decode(bitmap, hints).text?.takeIf { it.isNotBlank() }?.let(::ScanResult)
            } catch (_: ReaderException) {
                // A frame without a readable QR code is normal.
            } finally { reader.reset() }
        }
        return null
    }
}
