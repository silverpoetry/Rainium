package silverpoetry.rainium.browser

/** Preserve the complete destination, including path case, query and fragment. */
data class Bookmark(val url: String, val title: String, val folder: String = "") {
    val origin = requireNotNull(validatedOrigin(url, title, folder))

    companion object {
        const val MAX_URL = 8192
        const val MAX_TITLE = 512
        const val MAX_FOLDER = 128

        fun valid(url: String, title: String, folder: String): Boolean =
            validatedOrigin(url, title, folder) != null

        private fun validatedOrigin(url: String, title: String, folder: String): IconOrigin? =
            if (url.length <= MAX_URL && title.length <= MAX_TITLE && title.isNotBlank() && title == title.trim() &&
                folder.length <= MAX_FOLDER && folder == folder.trim() &&
                !title.any(Char::isISOControl) && !folder.any(Char::isISOControl)) IconOrigin.from(url) else null

        fun fromPage(state: WindowState): Bookmark? {
            if (state.selected?.mode != BrowsingMode.REGULAR || state.home || state.loading ||
                state.failure != null || state.address.length > MAX_URL ||
                !NavigationPolicy.WEB.accepts(state.address)) return null
            val title = state.title.take(MAX_TITLE).filterNot(Char::isISOControl).trim()
                .ifEmpty { checkNotNull(NavigationPolicy.WEB.resolve(state.address)).host.take(MAX_TITLE) }
            return Bookmark(state.address, title)
        }
    }
}

data class SavedBookmark(val id: Long, val revision: Long, val value: Bookmark)
enum class BookmarkResult { SAVED, DUPLICATE, STALE }

enum class BookmarkOrder { RECENT, OLDEST, TITLE, SITE }

data class BookmarkPage(
    val items: List<SavedBookmark>, val more: Boolean, val unreadable: Int = 0,
) {
    /** A continuation repeats the last visible row. An edit, insert or removal can
     * make OFFSET point to a different boundary. Never append duplicate row keys. */
    fun appendIfCurrent(next: BookmarkPage): BookmarkPage? {
        if (unreadable > 0 || next.unreadable > 0 || !more || items.isEmpty() ||
            items.last() != next.items.firstOrNull()) return null
        val added = next.items.drop(1)
        val newIds = added.mapTo(HashSet()) { it.id }
        if (newIds.size != added.size || items.any { it.id in newIds }) return null
        return BookmarkPage(items + added, next.more)
    }
}

interface Bookmarks : AutoCloseable {
    suspend fun find(url: String): SavedBookmark?
    suspend fun search(query: String, before: Long? = null, limit: Int = PAGE_SIZE + 1): List<SavedBookmark>
    /** A partial search result must never be treated as a complete export. */
    suspend fun exportPage(before: Long?): List<SavedBookmark>
    suspend fun save(previous: SavedBookmark?, value: Bookmark): BookmarkResult
    suspend fun remove(previous: SavedBookmark): Boolean

    suspend fun folders(): List<String>
    suspend fun browse(
        query: String, folder: String?, order: BookmarkOrder, offset: Int, limit: Int = PAGE_SIZE,
    ): BookmarkPage

    /** Null destination deletes. Apply the whole selection or leave it untouched on a stale revision. */
    suspend fun change(rows: List<SavedBookmark>, destination: String?): Boolean
    suspend fun restore(rows: List<SavedBookmark>): Boolean
    suspend fun importNew(items: List<Bookmark>): Int

    companion object { const val PAGE_SIZE = 50 }
}
