package silverpoetry.rainium.local

import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import silverpoetry.rainium.browser.*
import java.io.File
import java.util.UUID

/** Insert-only library merge. Both databases use the same transaction. The
 * commit row lets startup distinguish a completed import from a partial file write. */
internal class LibraryMerge(private val db: SQLiteDatabase) {
    private fun found(table: String, urls: List<String>): Set<String> = buildSet {
        urls.chunked(400).forEach { batch ->
            val marks = batch.joinToString(",") { "?" }
            db.rawQuery("SELECT url FROM $table WHERE url IN ($marks)", batch.toTypedArray()).use { rows ->
                while (rows.moveToNext()) add(rows.getString(0))
            }
        }
    }

    private fun committed(id: String): Boolean {
        if (DatabaseUtils.longForQuery(db, "SELECT COUNT(*) FROM sqlite_master WHERE type='table' " +
                "AND name='last_transfer'", null) == 0L) return false
        return DatabaseUtils.longForQuery(db, "SELECT COUNT(*) FROM last_transfer WHERE token=?",
            arrayOf(id)) == 1L
    }

    fun recover(point: RestorePoint) = point.recover(::committed)

    fun preview(payload: ProfilePayload, visits: List<Visit>): TransferSummary {
        val known = payload.bookmarks?.let { rows -> found("bookmarks", rows.map { it.url }) }.orEmpty()
        return TransferSummary(payload.describe().map { part ->
            when (part.section) {
                BackupSection.BOOKMARKS -> part.copy(existing = known.size)
                BackupSection.HISTORY -> {
                    val urls = visits.mapTo(hashSetOf()) { it.url }
                    val overlap = payload.history.orEmpty().count { it.url in urls }
                    val capacity = (VisitHistory.MAX_ENTRIES - urls.size).coerceAtLeast(0)
                    part.copy(existing = overlap, noSpace = (part.count - overlap - capacity).coerceAtLeast(0))
                }
                else -> part
            }
        })
    }

    fun apply(historyPath: File, data: ProfilePayload, selected: Set<BackupSection>, point: RestorePoint,
              pictures: Set<String>, saveFiles: () -> Unit): TransferSummary {
        val history = BackupSection.HISTORY in selected
        val parts = data.describe().filter { it.section in selected }.associateBy { it.section }.toMutableMap()
        val token = UUID.randomUUID().toString()
        recover(point)
        if (history) {
            require(historyPath.isFile)
            db.execSQL("ATTACH DATABASE ? AS profile_log", arrayOf(historyPath.absolutePath))
        }
        try {
            point.capture(token, data, selected, pictures)
            db.beginTransaction()
            try {
                if (BackupSection.BOOKMARKS in selected) {
                    val bookmarks = requireNotNull(data.bookmarks)
                    val known = found("bookmarks", bookmarks.map { it.url })
                    db.compileStatement("INSERT INTO bookmarks(revision,url,title,folder) VALUES(1,?,?,?)").use { insert ->
                        // The newest bookmark must keep the largest identifier.
                        for (row in bookmarks.asReversed()) {
                            if (row.url in known) continue
                            insert.bindString(1, row.url)
                            insert.bindString(2, row.title)
                            insert.bindString(3, row.folder)
                            insert.executeInsert()
                        }
                    }
                    val key = BackupSection.BOOKMARKS
                    parts[key] = parts.getValue(key).copy(existing = known.size)
                }
                if (history) {
                    val rows = requireNotNull(data.history)
                    val count = DatabaseUtils.longForQuery(db, "SELECT COUNT(*) FROM profile_log.visits", null)
                    val limit = (VisitHistory.MAX_ENTRIES - count).coerceAtLeast(0).toInt()
                    val known = found("profile_log.visits", rows.map { it.url })
                    val additions = rows.filterNot { it.url in known }.sortedByDescending { it.time }.take(limit)
                    db.compileStatement("INSERT INTO profile_log.visits(id,url,host,title,visited) VALUES(?,?,?,?,?)").use { insert ->
                        for (row in additions.asReversed()) {
                            insert.bindString(1, UUID.randomUUID().toString())
                            insert.bindString(2, row.url)
                            insert.bindString(3, row.host)
                            insert.bindString(4, row.title)
                            insert.bindLong(5, row.time)
                            insert.executeInsert()
                        }
                    }
                    val key = BackupSection.HISTORY
                    parts[key] = parts.getValue(key).copy(existing = known.size,
                        noSpace = rows.size - known.size - additions.size)
                }
                saveFiles()
                db.execSQL("CREATE TABLE IF NOT EXISTS last_transfer(singleton INTEGER PRIMARY KEY, token TEXT NOT NULL)")
                db.execSQL("INSERT OR REPLACE INTO last_transfer(singleton,token) VALUES(1,?)", arrayOf(token))
                db.setTransactionSuccessful()
            } finally { db.endTransaction() }
            point.forget()
        } catch (failure: Exception) {
            try { recover(point) } catch (rollback: Exception) { failure.addSuppressed(rollback) }
            throw failure
        } finally {
            if (history) db.execSQL("DETACH DATABASE profile_log")
        }
        return TransferSummary(parts.values.toList())
    }
}
