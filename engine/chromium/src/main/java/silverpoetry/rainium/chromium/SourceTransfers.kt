package silverpoetry.rainium.chromium

import silverpoetry.rainium.browser.*
import java.util.function.Consumer

/** Chromium owns the transfer. Never persist its URLs, native handles or private completions. */
class SourceTransfers(private val source: SourceTabs) : WebTransfers {
    private class Entry(val task: WebTransfer, val links: DownloadLinks?)
    private val rates = TransferRates<String>()
    private val entries = mutableMapOf<String, Entry>()
    private val completed = linkedMapOf<String, Pair<TransferReference.Saved, DownloadLinks?>>()
    private val observers = mutableSetOf<() -> Unit>()
    private class Held(val review: DownloadReview, val reply: Consumer<Boolean>)
    private var nextReview = 0L
    private val held = linkedMapOf<String, Held>()
    private val reviewObservers = mutableSetOf<() -> Unit>()
    var attention: (Boolean, Boolean) -> Unit = { _, _ -> }
    private val openedAt = System.currentTimeMillis()
    var progress: (WebTransfer?) -> Unit = {}
    var started: () -> Unit = {}
    var published: (Long) -> Unit = {}

    // The provider may hide a flagged file, or still report it as 100% running.
    // Only the native review owns the decision. It outlives a tab or a list observer.
    fun requestReview(guid: String, name: String, size: Long, origin: String, privateMode: Boolean,
                      reply: Consumer<Boolean>) {
        val mode = if (privateMode) BrowsingMode.PRIVATE else BrowsingMode.REGULAR
        if (held.containsKey(guid) || completed.keys.any { it.substringAfterLast(':') == guid }) return
        held[guid] = Held(DownloadReview(++nextReview, name, size.coerceAtLeast(0), origin, mode), reply)
        if (entries.keys.removeAll { it.substringAfterLast(':') == guid }) {
            rates.retain(entries.keys)
            notifyObservers()
        }
        reviewChanged()
    }

    fun withdrawReview(guid: String) {
        if (held.remove(guid) != null) reviewChanged()
    }

    private fun reviewChanged() {
        attention(held.values.any { it.review.mode == BrowsingMode.REGULAR },
            held.values.any { it.review.mode == BrowsingMode.PRIVATE })
        reviewObservers.toList().forEach { it() }
    }

    override fun watchReviews(mode: BrowsingMode, change: Consumer<List<DownloadReview>>): AutoCloseable {
        val report = { change.accept(held.values.map { it.review }.filter { it.mode == mode }) }
        reviewObservers.add(report)
        report()
        return AutoCloseable { reviewObservers.remove(report) }
    }

    override fun decide(mode: BrowsingMode, review: DownloadReview, keep: Boolean): Boolean {
        if (review.mode != mode) return false
        val guid = held.entries.firstOrNull { it.value.review === review }?.key ?: return false
        val pending = held.remove(guid) ?: return false
        reviewChanged()
        pending.reply.accept(keep)
        return true
    }

    @JvmOverloads
    fun update(id: String, name: String, received: Long, total: Long, created: Long, privateMode: Boolean,
               phase: DownloadPhase?, resume: Boolean, links: DownloadLinks?, mediaId: Long,
               finishedAt: Long, initial: Boolean, sampledAt: Long = System.nanoTime() / 1_000_000L,
               issue: DownloadIssue? = null) {
        val mode = if (privateMode) BrowsingMode.PRIVATE else BrowsingMode.REGULAR
        if (phase != null && id in completed) return
        if (held.isNotEmpty()) {
            val guid = id.substringAfterLast(':')
            if (held.containsKey(guid)) {
                if (initial || phase == DownloadPhase.RUNNING || phase == DownloadPhase.PAUSED) return
                withdrawReview(guid)
            }
        }
        val old = entries.remove(id)
        if (phase != DownloadPhase.RUNNING || mode != old?.task?.mode || old.task.created != created) {
            rates.reset(id)
        }
        if (!initial && !privateMode && old == null && id !in completed && created >= openedAt &&
            (phase == DownloadPhase.RUNNING || (phase == null && mediaId > 0))) started()
        if (phase != null) {
            val reportedIssue = issue ?: if (phase == DownloadPhase.INTERRUPTED) DownloadIssue.INTERRUPTED else null
            val task = WebTransfer(id, name, received.coerceAtLeast(0), total.coerceAtLeast(0), created, mode,
                phase, resume, reportedIssue,
                if (phase == DownloadPhase.RUNNING) rates.observe(id, received, sampledAt) else null,
                mediaId.takeIf { !privateMode && it > 0 })
            entries[id] = Entry(task, links)
        } else if (mediaId > 0 && !privateMode) {
            val reference = TransferReference.Saved(mediaId, received.coerceAtLeast(0))
            val first = completed.put(id, reference to links) == null
            if (completed.size > 256) completed.remove(completed.keys.first())
            if (!initial && first && (old != null || finishedAt >= openedAt)) published(mediaId)
        }
        if (old != null || phase != null) notifyObservers()
    }

    fun removed(id: String) {
        rates.reset(id)
        completed.remove(id)
        if (entries.remove(id) != null) notifyObservers()
    }

    fun close() {
        rates.retain(emptySet())
        entries.clear()
        completed.clear()
        held.clear()
        reviewObservers.clear()
        attention = { _, _ -> }
        observers.clear()
        started = {}
        progress = {}
        published = {}
    }

    private fun notifyObservers() {
        progress(entries.values.map { it.task }.filter {
            it.mode == BrowsingMode.REGULAR && it.phase == DownloadPhase.RUNNING
        }.maxByOrNull { it.created })
        observers.toList().forEach { it() }
    }

    override fun watch(mode: BrowsingMode, change: Consumer<List<WebTransfer>>): AutoCloseable {
        val report = { change.accept(entries.values.map { it.task }.filter { it.mode == mode }.sortedByDescending { it.created }) }
        observers.add(report)
        report()
        return AutoCloseable { observers.remove(report) }
    }

    override fun control(mode: BrowsingMode, id: String, command: DownloadCommand): Boolean {
        val item = entries[id]?.task ?: return false
        return item.mode == mode && item.permits(command) && source.transfer(id, command)
    }

    override fun resolve(mode: BrowsingMode, reference: TransferReference, complete: Consumer<DownloadLinks?>): AutoCloseable {
        complete.accept(when (reference) {
            is TransferReference.Live -> entries[reference.guid]?.takeIf { it.task.mode == mode }?.links
            is TransferReference.Saved -> completed.values.firstOrNull {
                mode == BrowsingMode.REGULAR && it.first.mediaId == reference.mediaId && it.first.bytes == reference.bytes
            }?.second
        })
        return AutoCloseable {}
    }
}
