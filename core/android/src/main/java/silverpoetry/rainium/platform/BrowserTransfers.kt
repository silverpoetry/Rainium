package silverpoetry.rainium.platform

import silverpoetry.rainium.browser.*
import java.util.function.Consumer

/** Merge the two in-app sources before display, keeping private windows entirely separate. */
internal class BrowserTransfers(
    private val native: WebTransfers,
    private val packages: ExtensionTransfers,
) : WebTransfers by native {
    override fun watch(mode: BrowsingMode, change: Consumer<List<WebTransfer>>): AutoCloseable {
        if (mode != BrowsingMode.REGULAR) return native.watch(mode, change)
        var pages = emptyList<WebTransfer>()
        var files = emptyList<WebTransfer>()
        val first = native.watch(mode) { pages = it; change.accept(pages + files) }
        val second = packages.watch(mode) { files = it; change.accept(pages + files) }
        return AutoCloseable { first.close(); second.close() }
    }

    override fun control(mode: BrowsingMode, id: String, command: DownloadCommand): Boolean =
        if (id.startsWith("edge:")) mode == BrowsingMode.REGULAR && packages.control(mode, id, command)
        else native.control(mode, id, command)

    override fun resolve(mode: BrowsingMode, reference: TransferReference, complete: Consumer<DownloadLinks?>): AutoCloseable {
        if (mode == BrowsingMode.REGULAR && packages.expectedId(reference) != null)
            return packages.resolve(mode, reference, complete)
        return native.resolve(mode, reference, complete)
    }
}

fun WebTransfers.withPackages(host: android.content.Context): WebTransfers {
    val application = host.applicationContext as? ExtensionStore ?: return this
    return BrowserTransfers(this, application.packages)
}
