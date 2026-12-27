package silverpoetry.rainium.platform

import silverpoetry.rainium.browser.WebTransfer
import silverpoetry.rainium.browser.WebTransfers

/** Process-scoped download events. No network request, web address, file path or Activity is retained. */
interface TransferNotices {
    fun offerDownload(address: String): Boolean
    fun updateTransfer(owner: WebTransfers, item: WebTransfer, restoring: Boolean)
    fun releaseTransfer(id: String, completed: Boolean)
    /** A public MediaStore row can arrive before the first progress update or after its tab closes. */
    fun publishedTransfer(id: String, row: Long, name: String, size: Long)
    fun transferWindow(host: DownloadPermissionHost, visible: Boolean)

    companion object {
        const val LIVE = "browser-transfer"
        const val RESULT = "browser-transfer-result"
        val CHANNELS = listOf(LIVE, RESULT)
        const val OPEN = "silverpoetry.rainium.downloads.SHOW"
        const val VIEW = "silverpoetry.rainium.downloads.VIEW"
        const val CHOOSE = "silverpoetry.rainium.downloads.CHOOSE"
        const val ROW = "published-row"
    }
}

interface DownloadPermissionHost {
    fun confirmDownload(address: String): Boolean
    /** Visible regular transfers only. Never includes the URL or any credentials. */
    fun downloadProgress(transfer: WebTransfer?)
    fun manageDownloadPermission()
}
