package silverpoetry.rainium.platform

import android.net.Uri
import android.os.ParcelFileDescriptor
import silverpoetry.rainium.browser.PickStatus
import java.io.IOException

/** An inspected file supports repeatable reads and a definite length. The
 * browser engine only receives this handle, never an Android provider path. */
class UploadFile(
    val name: String, val size: Long, val mime: String?, private val reader: () -> ParcelFileDescriptor?,
) {
    init {
        require(size >= 0)
        require(name.isNotEmpty() && name != "." && name != ".." &&
            name.none { it == '/' || it == '\\' || it == '\u0000' })
    }

    @Throws(IOException::class)
    fun open(): ParcelFileDescriptor? = reader()
}

/** One owner releases every file in a batch on navigation or picker cancellation.
 * An extension URI must go through archive review, never the web upload branch. */
class DocumentSelection private constructor(
    val status: PickStatus,
    val documents: List<UploadFile> = emptyList(),
    private var cleanup: (() -> Unit)? = null,
    val extensionUri: Uri? = null,
    val expectedExtensionId: String? = null,
) : AutoCloseable {
    override fun close() {
        val release = cleanup
        cleanup = null
        release?.invoke()
    }

    companion object {
        fun selected(documents: List<UploadFile>, cleanup: () -> Unit): DocumentSelection {
            require(documents.isNotEmpty())
            return DocumentSelection(PickStatus.CHOSEN, documents.toList(), cleanup)
        }

        fun extension(uri: Uri, expectedId: String?): DocumentSelection {
            require(uri.scheme == "content" && (expectedId == null || expectedId.matches(Regex("[a-p]{32}"))))
            return DocumentSelection(PickStatus.CHOSEN, extensionUri = uri, expectedExtensionId = expectedId)
        }

        fun failed(status: PickStatus): DocumentSelection {
            require(status != PickStatus.CHOSEN)
            return DocumentSelection(status)
        }
    }
}
