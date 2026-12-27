package silverpoetry.rainium.local

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import silverpoetry.rainium.browser.Visit
import silverpoetry.rainium.browser.BrowserHealth
import silverpoetry.rainium.browser.BrowserFault
import silverpoetry.rainium.browser.VisitHistory
import silverpoetry.rainium.browser.VisitPage
import silverpoetry.rainium.browser.UnreadableLibrary
import silverpoetry.rainium.browser.BackupSection
import java.io.File
import java.util.concurrent.Executors
import kotlin.coroutines.suspendCoroutine

/** One process-wide queue orders writes, searches and deletion across activity recreation. */
class LocalHistory(context: Context, presentation: Boolean) : VisitHistory {
    private val name = if (presentation) "presentation-history.db" else "history.db"
    internal val path = File(context.noBackupFilesDir, name)
    private val database = object : ProfileDatabase(context, path) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE visits (id TEXT PRIMARY KEY, url TEXT UNIQUE NOT NULL, " +
                "host TEXT NOT NULL, title TEXT NOT NULL, visited INTEGER NOT NULL)")
            db.execSQL("CREATE INDEX recent ON visits(visited DESC)")
        }
    }

    private var closed = false

    private fun enqueue(block: (SQLiteDatabase) -> Unit) {
        io.execute {
            if (closed) return@execute
            try { block(database.writableDatabase) }
            catch (error: android.database.SQLException) {
                BrowserHealth.record(if (error is android.database.sqlite.SQLiteFullException)
                    BrowserFault.STORAGE_FULL else BrowserFault.HISTORY_WRITE)
                Log.w("ShellHistory", "History write failed")
            }
        }
    }

    private suspend fun <T> readWrite(block: (SQLiteDatabase) -> T): T = suspendCoroutine { continuation ->
        io.execute {
            continuation.resumeWith(runCatching {
                if (closed) throw android.database.SQLException("History store closed")
                block(database.writableDatabase)
            })
        }
    }

    override fun record(visit: Visit) = enqueue { db ->
        db.beginTransaction()
        try {
            val values = ContentValues().apply {
                put("id", visit.id)
                put("url", visit.url)
                put("host", visit.host)
                put("title", visit.title.take(512))
                put("visited", visit.time)
            }
            db.insertWithOnConflict("visits", null, values, SQLiteDatabase.CONFLICT_REPLACE)
            db.execSQL("DELETE FROM visits WHERE rowid IN (SELECT rowid FROM visits " +
                "ORDER BY visited DESC, rowid DESC LIMIT -1 OFFSET ${VisitHistory.MAX_ENTRIES})")
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    override fun title(id: String, title: String) = enqueue { db ->
        db.update("visits", ContentValues().apply { put("title", title.take(512)) }, "id=?", arrayOf(id))
    }

    override suspend fun find(query: String, limit: Int): List<Visit> = browse(query, limit).items

    internal suspend fun completeHistory(): List<Visit> {
        val page = browse("", VisitHistory.MAX_ENTRIES)
        val latest = System.currentTimeMillis() + 86_400_000L
        if (page.unreadable > 0 || page.more || page.items.any { it.time > latest }) {
            throw UnreadableLibrary(BackupSection.HISTORY)
        }
        return page.items
    }

    override suspend fun browse(query: String, limit: Int): VisitPage = readWrite { db ->
        val key = query.trim().take(256)
        val n = limit.coerceIn(1, VisitHistory.MAX_ENTRIES)
        val filter = if (key.isEmpty()) "" else "WHERE instr(lower(host),lower(?))>0 OR instr(lower(title),lower(?))>0 "
        val args = if (key.isEmpty()) emptyArray() else arrayOf(key, key)
        db.rawQuery(LibraryRows.visits + " " + filter +
            "ORDER BY visited DESC, rowid DESC LIMIT " + (n + 1), args).use { rows ->
            val result = LibraryRows.window(rows, n, BrowserFault.HISTORY_READ, LibraryRows::visit)
            VisitPage(result.items, result.more, result.unreadable)
        }
    }

    override suspend fun remove(id: String) {
        readWrite { it.delete("visits", "id=?", arrayOf(id)) }
    }

    override suspend fun removeMany(ids: Set<String>) {
        readWrite { db ->
            db.beginTransaction()
            try {
                ids.forEach { db.delete("visits", "id=?", arrayOf(it)) }
                db.setTransactionSuccessful()
            } finally { db.endTransaction() }
        }
    }

    override suspend fun countSince(since: Long): Int = readWrite { db ->
        require(since >= 0)
        android.database.DatabaseUtils.longForQuery(db, "SELECT COUNT(*) FROM visits WHERE visited>=?",
            arrayOf(since.toString())).toInt()
    }

    override suspend fun clearSince(since: Long) {
        require(since >= 0)
        if (since == 0L) clear()
        else readWrite { it.delete("visits", "visited>=?", arrayOf(since.toString())) }
    }

    override suspend fun clear() {
        readWrite { it.delete("visits", null, null) }
    }

    override fun close() { io.execute { closed = true; database.close() } }

    private companion object {
        val io = Executors.newSingleThreadExecutor()
    }
}
