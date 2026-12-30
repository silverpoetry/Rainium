package silverpoetry.rainium.platform

import android.net.Uri
import silverpoetry.rainium.browser.*

/** Only the online application supplies a store channel. No URI is exposed to web content. */
interface ExtensionStore {
    val packages: ExtensionTransfers
}

class SavedExtension(val uri: Uri, val name: String, val expectedId: String?)

class PackageStatus(val transfer: WebTransfer? = null, val file: SavedExtension? = null)

interface ExtensionTransfers : WebTransfers {
    fun start(product: EdgeProduct): Boolean
    fun removed(mediaId: Long)
    fun observe(product: EdgeProduct, listener: (PackageStatus?) -> Unit): AutoCloseable
    fun links(reference: TransferReference): DownloadLinks?
    fun expectedId(reference: TransferReference): String?
}

/** Only user-selected, verified files in the private cache are passed to Chromium. */
interface ExtensionFileHost {
    fun installLocalPackage(id: String, path: String, done: java.util.function.Consumer<String>): Boolean
}
