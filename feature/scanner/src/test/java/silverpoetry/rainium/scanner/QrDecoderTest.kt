package silverpoetry.rainium.scanner

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test

class QrDecoderTest {
    @Test fun onlyOrdinaryWebAddressesAreActionable() {
        assertEquals("http://nas:8888", ScanResult("http://nas:8888/album").authority)
        for (text in listOf("http://user@example.org", "intent://x", "tel:1234", "https://a@b.example",
            "WIFI:T:WPA;S:Private;;", "javascript:void(0)", "https://example.org/\u202etest", "普通文本")) {
            assertNull(ScanResult(text).destination)
        }
        assertEquals("box.example:8443", ScanResult("https://box.example:8443/x?x=1#title").authority)
    }

    @Test fun albumAndPaddedCameraFramesDecodeLocally() {
        val decoder = QrDecoder()
        val stride = 336
        val size = 320
        for (text in listOf("https://example.org/hello?x=1#ok", "你好，世界", "intent://test")) {
            val qr = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size,
                mapOf(EncodeHintType.CHARACTER_SET to "UTF-8"))
            val pixels = IntArray(size * size)
            val bytes = ByteBuffer.allocate(9 + stride * size)
            bytes.position(9)
            for (y in 0 until size) for (x in 0 until size) {
                val black = qr[x, y]
                pixels[y * size + x] = if (black) 0xff000000.toInt() else -1
                bytes.put(9 + y * stride + x, if (black) 0 else -1)
            }
            assertEquals(text, decoder.pixels(size, size, pixels)?.text)
            assertEquals(text, decoder.frame(size, size, bytes, stride)?.text)
            assertEquals(9, bytes.position())
            assertNull(decoder.frame(size, size, bytes, stride * 2))
            assertEquals(text, decoder.pixels(size, size, pixels.map { it xor 0xffffff }.toIntArray())?.text)
        }
        assertNull(decoder.pixels(100, 100, IntArray(10000)))
    }
}
