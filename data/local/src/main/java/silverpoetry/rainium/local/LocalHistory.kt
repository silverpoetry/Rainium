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
    @Volatile var onImport: Runnable? = null
    @Volatile var onRemove: ((List<String>) -> Unit)? = null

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

    // A profile-local receipt. This table is never included in a portable history export.
    private fun SQLiteDatabase.ensureSeedTable() {
        execSQL("CREATE TABLE IF NOT EXISTS chromium_seeded(version INTEGER PRIMARY KEY)")
    }

    suspend fun engineSeeded(): Boolean = readWrite { db ->
        db.ensureSeedTable()
        db.rawQuery("SELECT 1 FROM chromium_seeded WHERE version=1", null).use { it.moveToFirst() }
    }

    suspend fun setEngineSeeded(seeded: Boolean) = readWrite { db ->
        db.ensureSeedTable()
        db.execSQL(if (seeded) "INSERT OR IGNORE INTO chromium_seeded VALUES(1)"
            else "DELETE FROM chromium_seeded WHERE version=1")
    }

    override fun record(visit: Visit) = enqueue { db -> append(db, visit) }

    private fun append(db: SQLiteDatabase, visit: Visit) {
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
        removeMany(setOf(id))
    }

    override suspend fun removeMany(ids: Set<String>) {
        readWrite { db ->
            db.beginTransaction()
            try {
                val urls = mutableListOf<String>()
                ids.chunked(400).forEach { batch ->
                    val keys = batch.toTypedArray()
                    val match = "id IN (" + batch.joinToString(",") { "?" } + ")"
                    db.rawQuery("SELECT url FROM visits WHERE " + match, keys).use { rows ->
                        while (rows.moveToNext()) urls.add(rows.getString(0))
                    }
                    db.delete("visits", match, keys)
                }
                db.setTransactionSuccessful()
                urls
            } finally { db.endTransaction() }
        }.also { if (it.isNotEmpty()) onRemove?.invoke(it) }
    }

    /** Chromium uses half-open time ranges. An empty URL list is a time-only deletion. */
    fun removeFromEngine(urls: List<String>, start: Long, end: Long, done: Runnable) = enqueue { db ->
        val times = arrayOf(start.toString(), end.toString())
        val range = "visited >= ? AND visited < ?"
        db.beginTransaction()
        try {
            if (urls.isEmpty()) db.delete("visits", range, times)
            else urls.map { it.substringBefore('#') }.chunked(400).forEach { batch ->
                val match = batch.joinToString(",") { "?" }
                db.delete("visits", range + " AND url IN ($match)", times + batch)
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        done.run()
    }

    fun addFromEngine(url: String, title: String, time: Long, done: Runnable) {
        val row = Visit.create(url, silverpoetry.rainium.browser.BrowsingMode.REGULAR) ?: return
        if (time <= 0L || row.origin == null) return
        enqueue { db ->
            val exists = db.rawQuery("SELECT visited FROM visits WHERE url=?", arrayOf(row.url)).use {
                it.moveToFirst() && it.getLong(0) >= time
            }
            if (!exists) {
                append(db, row.copy(title = title.take(512), time = time))
                done.run()
            }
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
