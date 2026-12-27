package silverpoetry.rainium.browser

/** Monotonic time and cumulative bytes only. No path, URL, system clock or saved history. */
data class TransferRate(val bytesPerSecond: Long?, val sampledAt: Long) {
    fun at(now: Long): Long? = when {
        now < sampledAt -> null
        now - sampledAt >= STALL -> 0L
        else -> bytesPerSecond
    }

    fun remainingSeconds(done: Long, length: Long, now: Long): Long? {
        val speed = at(now)?.takeIf { it > 0 } ?: return null
        if (done < 0 || length <= done) return null
        return 1L + (length - done - 1L) / speed
    }

    companion object { const val STALL = 4000L }
}

/** Short moving window. A transfer that resumes or restarts always gets a new baseline. */
class TransferRates<K> {
    private class Sample(var time: Long, var bytes: Long) {
        var last = time
        var latest = bytes
        var value = TransferRate(null, time)
    }
    private val samples = mutableMapOf<K, Sample>()

    fun observe(key: K, received: Long, now: Long): TransferRate {
        val bytes = received.coerceAtLeast(0)
        val old = samples[key]
        if (old == null || bytes < old.latest || now < old.last || now - old.last > TransferRate.STALL * 2) {
            return Sample(now, bytes).also { samples[key] = it }.value
        }
        old.last = now
        old.latest = bytes
        val elapsed = now - old.time
        if (elapsed < 500) return old.value
        val current = ((bytes - old.bytes).toDouble() / elapsed * 1000).toLong()
        val previous = old.value.at(now)
        val speed = when {
            previous == null || previous == 0L || current == 0L || elapsed >= 3000 -> current
            else -> (current * .55 + previous * .45).toLong()
        }
        old.value = TransferRate(speed, now)
        old.time = now
        old.bytes = bytes
        return old.value
    }
    fun reset(key: K) { samples.remove(key) }
    fun retain(keys: Set<K>) { samples.keys.retainAll(keys) }
}
