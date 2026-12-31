package silverpoetry.rainium.local

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import silverpoetry.rainium.browser.*
import java.io.File
import java.util.concurrent.Executors
import kotlin.coroutines.suspendCoroutine

/** Independent of the visit log. Queue closure after outstanding work on the same thread. */
class LocalBookmarks(context: Context, root: File) : Bookmarks {
    private val helper = object : ProfileDatabase(context, File(root, "bookmarks.db")) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE bookmarks (id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "revision INTEGER NOT NULL, url TEXT UNIQUE NOT NULL, title TEXT NOT NULL, folder TEXT NOT NULL)")
        }
    }

    private var closed = false
    @Volatile var onEdit: Runnable? = null
    private suspend fun <T> mutate(block: (SQLiteDatabase) -> T): T =
        access { db -> block(db).also { onEdit?.run() } }
    /** The archive coordinator shares this serialized connection so a bookmark edit
     * cannot interleave between conflict detection and the import commit. */
    internal suspend fun <T> access(block: (SQLiteDatabase) -> T): T = suspendCoroutine { continuation ->
        io.execute {
            continuation.resumeWith(runCatching {
                if (closed) throw android.database.SQLException("Bookmark store closed")
                block(helper.writableDatabase)
            })
        }
    }

    override suspend fun find(url: String): SavedBookmark? = access { db ->
        db.rawQuery(LibraryRows.bookmarks + " WHERE url=?", arrayOf(url)).use {
            if (!it.moveToFirst()) null else LibraryRows.bookmark(it) ?: run {
                BrowserHealth.record(BrowserFault.BOOKMARK_READ)
                // Never offer to overwrite an unreadable existing item as a new one.
                throw android.database.SQLException("Unreadable bookmark")
            }
        }
    }

    override suspend fun search(query: String, before: Long?, limit: Int): List<SavedBookmark> =
        readPage(query, before, limit, strict = false)

    override suspend fun exportPage(before: Long?): List<SavedBookmark> =
        readPage("", before, Bookmarks.PAGE_SIZE, strict = true)

    private suspend fun readPage(
        query: String, before: Long?, limit: Int, strict: Boolean,
    ): List<SavedBookmark> = access { db ->
        require(limit in 1..Bookmarks.PAGE_SIZE + 1)
        val term = query.trim().take(256)
        val clauses = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (before != null) {
            clauses.add("id<?")
            args.add(before.toString())
        }
        if (term.isNotEmpty()) {
            clauses.add("(instr(lower(title),lower(?))>0 OR instr(lower(url),lower(?))>0 OR instr(lower(folder),lower(?))>0)")
            repeat(3) { args.add(term) }
        }
        val filter = if (clauses.isEmpty()) "" else clauses.joinToString(" AND ", " WHERE ")
        db.rawQuery(LibraryRows.bookmarks + filter + " ORDER BY id DESC LIMIT " + limit,
            args.toTypedArray()).use { rows ->
            val result = LibraryRows.window(rows, limit, BrowserFault.BOOKMARK_READ, LibraryRows::bookmark)
            if (strict && result.unreadable > 0) throw UnreadableLibrary(BackupSection.BOOKMARKS)
            result.items
        }
    }

    override suspend fun save(previous: SavedBookmark?, value: Bookmark): BookmarkResult = mutate { db ->
        val values = ContentValues().apply {
            put("url", value.url)
            put("title", value.title)
            put("folder", value.folder)
            put("revision", (previous?.revision ?: 0L) + 1)
        }
        try {
            if (previous == null) db.insertOrThrow("bookmarks", null, values)
            else if (db.update("bookmarks", values, MATCH, previous.args()) == 0) return@mutate BookmarkResult.STALE
            BookmarkResult.SAVED
        } catch (_: SQLiteConstraintException) {
            BookmarkResult.DUPLICATE
        }
    }

    override suspend fun remove(previous: SavedBookmark): Boolean = mutate {
        it.delete("bookmarks", MATCH, previous.args()) == 1
    }

    override suspend fun folders(): List<String> = access { db ->
        db.rawQuery("SELECT DISTINCT " + LibraryRows.folder + " FROM bookmarks ORDER BY folder COLLATE NOCASE",
            null).use { rows ->
            buildList {
                while (rows.moveToNext()) {
                    val value = rows.getString(0)
                    if (LibraryRows.validFolder(value)) add(value)
                }
            }
        }
    }

    override suspend fun browse(
        query: String, folder: String?, order: BookmarkOrder, offset: Int, limit: Int,
    ) = access { db ->
        require(offset >= 0 && limit in 1 until Int.MAX_VALUE)
        val args = mutableListOf<String>()
        val filter = buildString {
            if (folder != null) {
                append(" AND folder=?")
                args.add(folder)
            }
            if (query.isNotBlank()) {
                append(" AND (instr(lower(title),lower(?))>0 OR instr(lower(url),lower(?))>0 OR instr(lower(folder),lower(?))>0)")
                repeat(3) { args.add(query.trim().take(256)) }
            }
        }
        val sort = when (order) {
            BookmarkOrder.RECENT -> "id DESC"
            BookmarkOrder.OLDEST -> "id ASC"
            BookmarkOrder.TITLE -> "title COLLATE LOCALIZED, id DESC"
            BookmarkOrder.SITE -> "url COLLATE NOCASE, id DESC"
        }
        args.add((limit + 1).toString())
        args.add(offset.toString())
        db.rawQuery(LibraryRows.bookmarks + " WHERE 1" + filter + " ORDER BY " + sort + " LIMIT ? OFFSET ?",
            args.toTypedArray()).use { rows ->
            val result = LibraryRows.window(rows, limit, BrowserFault.BOOKMARK_READ, LibraryRows::bookmark)
            BookmarkPage(result.items, result.more, result.unreadable)
        }
    }

    private inline fun SQLiteDatabase.atomic(block: () -> Boolean): Boolean {
        beginTransaction()
        return try {
            block().also { if (it) setTransactionSuccessful() }
        } catch (_: SQLiteConstraintException) {
            false
        } finally { endTransaction() }
    }

    override suspend fun change(rows: List<SavedBookmark>, destination: String?) = mutate { db ->
        db.atomic {
            rows.all { row ->
                if (destination == null) db.delete("bookmarks", MATCH, row.args()) == 1
                else {
                    val item = row.value.copy(folder = destination)
                    val fields = ContentValues().apply {
                        put("folder", item.folder)
                        put("revision", row.revision + 1)
                    }
                    db.update("bookmarks", fields, MATCH, row.args()) == 1
                }
            }
        }
    }

    override suspend fun restore(rows: List<SavedBookmark>) = mutate { db ->
        db.atomic {
            rows.all { row ->
                db.insertOrThrow("bookmarks", null, row.value.fields().apply {
                    put("id", row.id)
                    put("revision", row.revision + 1)
                }) > 0
            }
        }
    }

    private fun Bookmark.fields() = ContentValues().apply {
        put("url", url)
        put("title", title)
        put("folder", folder)
        put("revision", 1L)
    }

    override suspend fun importNew(items: List<Bookmark>) = mutate { db ->
        var inserted = 0
        if (!db.atomic {
            for (item in items) {
                if (db.insertWithOnConflict("bookmarks", null, item.fields(), SQLiteDatabase.CONFLICT_IGNORE) > 0) inserted++
            }
            true
        }) throw android.database.SQLException("Bookmark import failed")
        inserted
    }

    override fun close() { io.execute { closed = true; helper.close() } }

    private companion object {
        const val MATCH = "id=? AND revision=?"
        fun SavedBookmark.args() = arrayOf(id.toString(), revision.toString())
        val io = Executors.newSingleThreadExecutor()
    }
}
