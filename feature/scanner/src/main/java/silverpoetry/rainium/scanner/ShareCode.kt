package silverpoetry.rainium.scanner

import android.graphics.Bitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.WriterException
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** The quiet zone is part of the symbol. Do not truncate links or upload them for shortening. */
object ShareCode {
    internal fun pixels(text: String, edge: Int): IntArray? {
        if (edge !in 256..1024 || text.isBlank() || text.length > 2300) return null
        val matrix = try {
            QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, edge, edge,
                mapOf(EncodeHintType.CHARACTER_SET to "UTF-8", EncodeHintType.MARGIN to 4,
                    EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M))
        } catch (_: WriterException) { return null }
        return IntArray(edge * edge) { at -> if (matrix[at % edge, at / edge]) 0xff101010.toInt() else -1 }
    }

    fun bitmap(text: String): Bitmap? =
        pixels(text, 768)?.let { Bitmap.createBitmap(it, 768, 768, Bitmap.Config.ARGB_8888) }
}
