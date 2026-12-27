package silverpoetry.rainium.browser

import java.util.UUID

data class Visit(val url: String, val title: String, val time: Long, val id: String) {
    // Reuse the validated origin for site grouping, captions and the icon.
    val origin = IconOrigin.from(url)
    val host: String get() = origin?.label.orEmpty()

    companion object {
        fun create(url: String, mode: BrowsingMode): Visit? {
            if (mode != BrowsingMode.REGULAR || url.length > 8192 || !NavigationPolicy.WEB.accepts(url)) return null
            return Visit(url.substringBefore('#'), "", System.currentTimeMillis(), UUID.randomUUID().toString())
        }
    }
}

data class VisitPage(val items: List<Visit>, val more: Boolean, val unreadable: Int = 0)

/** Writes enqueue immediately. A delayed title may update only the original row. */
interface VisitHistory : AutoCloseable {
    fun record(visit: Visit)
    fun title(id: String, title: String)
    suspend fun find(query: String, limit: Int): List<Visit>
    suspend fun browse(query: String, limit: Int): VisitPage {
        val n = limit.coerceIn(1, MAX_ENTRIES)
        val rows = find(query, n + 1)
        return VisitPage(rows.take(n), rows.size > n)
    }
    suspend fun remove(id: String)
    suspend fun removeMany(ids: Set<String>) { for (id in ids) remove(id) }
    suspend fun clear()
    suspend fun countSince(since: Long): Int = find("", MAX_ENTRIES).count { it.time >= since }
    suspend fun clearSince(since: Long) {
        require(since >= 0)
        if (since == 0L) clear()
        else removeMany(find("", MAX_ENTRIES).filter { it.time >= since }.mapTo(mutableSetOf()) { it.id })
    }

    companion object { const val MAX_ENTRIES = 5000 }
}
