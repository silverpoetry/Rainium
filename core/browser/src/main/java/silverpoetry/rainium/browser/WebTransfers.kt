package silverpoetry.rainium.browser

import java.util.function.Consumer

/** A public file is owned by MediaStore after publication. This API exposes only
 * in-flight tasks and interruptions. No URL, referrer, cookie or private file path. */
data class WebTransfer(
    val id: String,
    val name: String,
    val received: Long,
    val total: Long,
    val created: Long,
    val mode: BrowsingMode,
    val phase: DownloadPhase,
    val canResume: Boolean,
    val issue: DownloadIssue? = null,
    val rate: TransferRate? = null,
    val mediaId: Long? = null,
) {
    fun permits(command: DownloadCommand): Boolean = when (command) {
        DownloadCommand.PAUSE -> phase == DownloadPhase.RUNNING
        DownloadCommand.RESUME -> canResume && phase != DownloadPhase.RUNNING
        DownloadCommand.CANCEL -> phase != DownloadPhase.INTERRUPTED
        DownloadCommand.FORGET -> phase == DownloadPhase.INTERRUPTED
    }

    fun resumeRejected(): WebTransfer {
        require(permits(DownloadCommand.RESUME))
        return copy(phase = DownloadPhase.INTERRUPTED, canResume = false,
            issue = DownloadIssue.RESUME_FAILED, rate = null)
    }

    override fun toString() = "WebTransfer($phase)"
}

enum class DownloadIssue {
    STORAGE_FULL, PERMISSION, NAME, TOO_LARGE, SECURITY, CONTENT, NETWORK, TIMEOUT,
    WRITE, TRANSIENT, LONG_NAME, SAME_FILE, REQUEST, CANCELED, PROCESS_STOPPED,
    NO_RANGE, RESUME_FAILED, ACCOUNT, CERTIFICATE, SERVER, REDIRECT, INTERRUPTED, WAITING_WIFI, RETRYING,
}

enum class DownloadPhase { RUNNING, PAUSED, INTERRUPTED }
enum class DownloadCommand { PAUSE, RESUME, CANCEL, FORGET }

/** Scoped to one explicit download panel and its regular browser tab. Starting is not completion. */
interface DownloadSource : AutoCloseable {
    fun enqueue(address: String): Boolean
}

/** One decision for a file held by Chromium. Identity, not a filename, authorizes a reply. */
class DownloadReview(val id: Long, val name: String, val size: Long, val origin: String, val mode: BrowsingMode) {
    override fun toString() = "DownloadReview()"
}

/** All methods, callbacks and close run on the browser thread. */
interface WebTransfers {
    fun watchReviews(mode: BrowsingMode, change: Consumer<List<DownloadReview>>): AutoCloseable {
        change.accept(emptyList())
        return AutoCloseable {}
    }
    fun decide(mode: BrowsingMode, review: DownloadReview, keep: Boolean): Boolean = false
    fun watch(mode: BrowsingMode, change: Consumer<List<WebTransfer>>): AutoCloseable
    fun control(mode: BrowsingMode, id: String, command: DownloadCommand): Boolean
    fun resolve(mode: BrowsingMode, reference: TransferReference, complete: Consumer<DownloadLinks?>): AutoCloseable
}
