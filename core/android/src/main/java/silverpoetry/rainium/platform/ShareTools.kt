package silverpoetry.rainium.platform

import android.graphics.Bitmap

/** Render a QR symbol locally. Pinning can only request system launcher confirmation. */
interface ShareTools {
    fun qrCode(text: String): Bitmap?
    fun canPin(): Boolean
    fun requestPin(title: String?, url: String, icon: Bitmap?): Boolean
}
