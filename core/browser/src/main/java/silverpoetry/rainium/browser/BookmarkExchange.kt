package silverpoetry.rainium.browser

/** A node in a regular Chromium profile. Extension IDs belong to the Chromium tree only. */
data class TreeBookmark(val node: Long, val value: Bookmark)
data class BookmarkPair(val local: Long, val revision: Long, val node: Long, val url: String)
data class TreeWrite(val local: Long, val revision: Long, val current: TreeBookmark?, val value: Bookmark?)
data class LocalWrite(val current: SavedBookmark?, val peer: TreeBookmark?)
data class BookmarkEdits(val toTree: List<TreeWrite>, val toLocal: List<LocalWrite>)

/** Both sides may have changed while the window was closed. A URL may appear in several
 * Chromium folders. The local list represents one such node. Never sweep its siblings. */
object BookmarkExchange {
    fun plan(rows: List<SavedBookmark>, tree: List<TreeBookmark>, stored: List<BookmarkPair>,
             unavailable: Set<Long> = emptySet(), observed: Set<Long> = emptySet()): BookmarkEdits {
        val local = rows.associateBy { it.id }
        val nodes = tree.associateBy { it.node }
        // Chromium may not have flushed its last changes before the previous process exited.
        // On startup a missing (or recycled) node id proves neither deletion nor a URL edit.
        // Reconcile those rows by URL like first use, including after a partial rebuild.
        val pairs = stored.filter { pair ->
            pair.node in observed || pair.node in unavailable || nodes[pair.node]?.value?.url == pair.url
        }
        val linked = pairs.associateBy { it.local }
        val claimed = pairs.mapTo(hashSetOf()) { it.node }
        val reserved = rows.mapTo(hashSetOf()) { it.value.url }
        val byUrl = tree.filterNot { it.node in claimed }.associateBy { it.value.url }
        val push = mutableListOf<TreeWrite>()
        val pull = mutableListOf<LocalWrite>()
        for (pair in pairs) {
            // A node that became managed or no longer represents a supported URL still exists.
            if (pair.node in unavailable) continue
            val row = local[pair.local]
            val peer = nodes[pair.node]
            if (row == null) {
                if (peer != null && peer.value.url == pair.url)
                    push += TreeWrite(pair.local, pair.revision, peer, null)
                continue
            }
            if (row.revision != pair.revision) {
                push += TreeWrite(row.id, row.revision, peer, row.value)
            } else if (peer == null) {
                val duplicate = byUrl[row.value.url]
                if (duplicate != null) claimed += duplicate.node
                pull += LocalWrite(row, duplicate)
            } else if (row.value != peer.value) {
                // A duplicate URL must not replace another local bookmark.
                if (peer.value.url == row.value.url || reserved.add(peer.value.url))
                    pull += LocalWrite(row, peer)
            }
        }
        for (row in rows) {
            if (row.id in linked) continue
            val match = byUrl[row.value.url]?.takeIf { claimed.add(it.node) }
            push += TreeWrite(row.id, row.revision, match, row.value)
        }
        for (peer in tree) {
            if (peer.node !in claimed && reserved.add(peer.value.url)) pull += LocalWrite(null, peer)
        }
        return BookmarkEdits(push, pull)
    }
}
