package silverpoetry.rainium

import android.database.SQLException
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.local.*
import silverpoetry.rainium.window.BrowserActions
import java.util.concurrent.atomic.AtomicLong

/** All calls into Chromium run on the window thread. Each scan is incremental and can be
 * invalidated by a new native event. An incomplete tree is never interpreted as deletion. */
interface LibraryEngine : AutoCloseable, silverpoetry.rainium.window.StoreCatalog {
    fun start(listener: LibraryEvents)
    fun begin(): Boolean
    fun scan(into: MutableList<TreeBookmark>, unavailable: MutableSet<Long>): Int
    fun apply(write: TreeWrite): Long
    fun removeVisits(urls: List<String>)
    fun importVisits(visits: List<Visit>, finished: Runnable): Boolean
}

interface LibraryEvents {
    fun recordNavigation(url: String): Boolean
    fun treeChanged()
    fun added(url: String, title: String, time: Long)
    fun removed(urls: List<String>, start: Long, end: Long)
}

internal class ProfileLibrary(
    private val engine: LibraryEngine,
    private val profile: BrowserProfile,
    private val actions: BrowserActions,
    parent: CoroutineScope,
    private val shouldRecord: (String) -> Boolean,
) : LibraryEvents, AutoCloseable {
    private val job = SupervisorJob(parent.coroutineContext[Job])
    private val scope = CoroutineScope(parent.coroutineContext + job + Dispatchers.Main.immediate)
    private val edits = Channel<Unit>(Channel.CONFLATED)
    private val generation = AtomicLong()
    // Only a completed scan in this live profile can establish a baseline for deletions.
    private var observed = hashSetOf<Long>()
    private val historyEpoch = AtomicLong()
    private val log = profile.log
    private val refresh = Runnable { scope.launch { actions.libraryChanged(false) } }

    init {
        profile.books.onEdit = Runnable { treeChanged() }
        log.onRemove = { urls ->
            historyEpoch.incrementAndGet()
            scope.launch { engine.removeVisits(urls) }
        }
        log.onImport = Runnable { importHistory(force = true) }
        engine.start(this)
        actions.storeUpdates.catalog = engine
        scope.launch {
            for (event in edits) {
                delay(120)
                while (edits.tryReceive().isSuccess) { /* coalesce imports */ }
                try { synchronize(generation.get()) }
                catch (_: SQLException) { BrowserHealth.record(BrowserFault.BOOKMARK_READ) }
            }
        }
        importHistory()
    }

    override fun treeChanged() {
        generation.incrementAndGet()
        edits.trySend(Unit)
    }

    private suspend fun synchronize(scan: Long) {
        if (!engine.begin()) return
        val rows = ArrayList<TreeBookmark>()
        val unavailable = hashSetOf<Long>()
        while (generation.get() == scan && job.isActive) {
            when (engine.scan(rows, unavailable)) {
                -1 -> return
                0 -> break
                else -> delay(16)
            }
        }
        if (!job.isActive || generation.get() != scan) return
        val result = profile.books.mergeTree(rows, unavailable, observed) {
            job.isActive && generation.get() == scan
        } ?: return
        if (!job.isActive) return
        observed = rows.mapTo(hashSetOf()) { it.node }
        if (result.toLocal.isNotEmpty()) actions.libraryChanged(true)
        for (page in result.toTree.chunked(32)) {
            if (generation.get() != scan || !job.isActive) return
            val accepted = page.mapNotNull { write ->
                engine.apply(write).takeIf { it > 0 }?.let { write to it }
            }
            if (accepted.isNotEmpty()) {
                profile.books.acknowledge(accepted)
                for ((write, node) in accepted) {
                    if (write.value == null) observed.remove(node) else observed.add(node)
                }
            }
            if (page.size == 32) delay(16)
        }
    }

    private fun importHistory(force: Boolean = false) {
        val epoch = historyEpoch.incrementAndGet()
        scope.launch {
            try {
                if (force) log.setEngineSeeded(false)
                delay(1800)
                if (historyEpoch.get() != epoch || log.engineSeeded()) return@launch
                // Chromium records subsequent navigations itself. Only backfill pre-existing
                // local records and explicit imports, with one outstanding native query at a time.
                for (page in log.find("", VisitHistory.MAX_ENTRIES).chunked(128)) {
                    ensureActive()
                    if (historyEpoch.get() != epoch) return@launch
                    val done = CompletableDeferred<Unit>()
                    if (!engine.importVisits(page) { done.complete(Unit) }) return@launch
                    withTimeoutOrNull(15_000) { done.await() } ?: return@launch
                    delay(16)
                }
                if (job.isActive && historyEpoch.get() == epoch) log.setEngineSeeded(true)
            } catch (_: SQLException) { BrowserHealth.record(BrowserFault.HISTORY_READ) }
        }
    }

    override fun recordNavigation(url: String) = job.isActive && shouldRecord(url)

    override fun added(url: String, title: String, time: Long) {
        if (job.isActive) log.addFromEngine(url, title, time, refresh)
    }

    override fun removed(urls: List<String>, start: Long, end: Long) {
        historyEpoch.incrementAndGet()
        if (job.isActive) log.removeFromEngine(urls, start, end, refresh)
    }

    override fun close() {
        job.cancel()
        profile.books.onEdit = null
        log.onRemove = null
        log.onImport = null
        edits.close()
        actions.storeUpdates.catalog = null
        engine.close()
    }
}
