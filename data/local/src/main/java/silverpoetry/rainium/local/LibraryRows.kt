package silverpoetry.rainium.local

import android.database.Cursor
import silverpoetry.rainium.browser.*

/** A readable database may still contain rows from an older or interrupted import.
 * Bound text in SQL before CursorWindow copies it. Never coerce a blob into a URL,
 * repair an address by guessing a scheme or change a row as a side effect of reading. */
internal object LibraryRows {
    private fun text(column: String, maxChars: Int) =
        "CASE WHEN typeof($column)='text' AND length(CAST($column AS BLOB)) <= " +
            (4 * maxChars) + " THEN $column END AS $column"

    private fun integer(column: String) =
        "CASE WHEN typeof($column)='integer' THEN $column END AS $column"

    val folder = text("folder", Bookmark.MAX_FOLDER)
    val bookmarks = "SELECT id," + integer("revision") + "," + text("url", Bookmark.MAX_URL) +
        "," + text("title", Bookmark.MAX_TITLE) + "," + folder + " FROM bookmarks"
    val visits = "SELECT " + text("url", 8192) + "," + text("title", 512) + "," +
        integer("visited") + "," + text("id", 256) + " FROM visits"

    fun validFolder(value: String?) = value != null && value.length <= Bookmark.MAX_FOLDER &&
        value == value.trim() && value.none(Char::isISOControl)

    fun bookmark(row: Cursor): SavedBookmark? {
        if ((0..4).any(row::isNull)) return null
        val version = row.getLong(1)
        if (version < 0 || version == Long.MAX_VALUE) return null
        val value = try {
            Bookmark(row.getString(2), row.getString(3), row.getString(4))
        } catch (_: IllegalArgumentException) {
            return null
        }
        return SavedBookmark(row.getLong(0), version, value)
    }

    fun visit(row: Cursor): Visit? {
        if ((0..3).any(row::isNull)) return null
        val url = row.getString(0)
        val title = row.getString(1)
        val time = row.getLong(2)
        val id = row.getString(3)
        if (url.length > 8192 || '#' in url ||
            time < 0 || title.length > 512 || id.isBlank() || id.length > 256 || id.any(Char::isISOControl)) return null
        return Visit(url, title, time, id).takeIf { it.origin != null }
    }

    /** Count positions in the database, including unreadable ones, to keep
     * Load more reachable even if the whole first page was skipped. */
    inline fun <T> window(rows: Cursor, limit: Int, fault: BrowserFault, decode: (Cursor) -> T?): Window<T> {
        val items = ArrayList<T>()
        var skipped = 0
        while (items.size + skipped < limit && rows.moveToNext()) {
            val value = decode(rows)
            if (value == null) skipped++ else items.add(value)
        }
        if (skipped > 0) BrowserHealth.record(fault)
        return Window(items, rows.moveToNext(), skipped)
    }

    data class Window<T>(val items: List<T>, val more: Boolean, val unreadable: Int)
}
