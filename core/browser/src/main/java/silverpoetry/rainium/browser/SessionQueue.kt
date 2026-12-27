package silverpoetry.rainium.browser

import java.lang.ref.WeakReference
import java.util.concurrent.Executor

/**
 * One FIFO executor for a profile's window lifetimes. Collapse only adjacent checkpoints
 * to the same writer. A read, explicit deletion or switch to another writer is a barrier.
 * Neither serialization nor comparisons of native state run on the caller's thread.
 */
class SessionQueue(private val serial: Executor) {
    fun interface Writer {
        /** True only when the atomic write or deletion succeeded. */
        fun persist(session: WindowSession?): Boolean
    }

    private class Pending(val owner: Writer, var snapshot: WindowSession?)
    private var tail: Pending? = null

    // Worker only. No session or activity should be kept alive for deduplication.
    private var lastWriter = WeakReference<Writer>(null)
    private var lastSaved = WeakReference<WindowSession>(null)

    @Synchronized
    fun read(block: () -> Unit) {
        tail = null
        serial.execute {
            lastWriter.clear()
            lastSaved.clear()
            block()
        }
    }

    @Synchronized
    fun write(owner: Writer, snapshot: WindowSession?) {
        val current = tail
        if (snapshot != null && current != null && current.owner === owner) {
            current.snapshot = snapshot
            return
        }
        val request = Pending(owner, snapshot)
        tail = request.takeIf { snapshot != null }
        serial.execute {
            val value = synchronized(this) {
                if (tail === request) tail = null
                request.snapshot
            }
            if (value != null && lastWriter.get() === owner && value.sameContents(lastSaved.get())) return@execute
            lastWriter.clear()
            lastSaved.clear()
            if (owner.persist(value) && value != null) {
                lastWriter = WeakReference(owner)
                lastSaved = WeakReference(value)
            }
        }
    }
}
