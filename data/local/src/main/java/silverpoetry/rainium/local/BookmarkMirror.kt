package silverpoetry.rainium.local

import android.database.sqlite.SQLiteDatabase
import silverpoetry.rainium.browser.*

/** A local ID survives rename and folder moves. A Chromium node also survives URL edits.
 * Keep the relation out of exported bookmarks. No compared rows are deleted on a failed scan. */
private fun SQLiteDatabase.link(id: Long, revision: Long, node: Long, url: String) {
    execSQL("INSERT OR REPLACE INTO chromium_nodes(local_id, revision, node_id, url) VALUES(?,?,?,?)",
        arrayOf<Any>(id, revision, node, url))
}

suspend fun LocalBookmarks.mergeTree(tree: List<TreeBookmark>, unavailable: Set<Long>,
                                    observed: Set<Long>, current: () -> Boolean): BookmarkEdits? =
    access { db ->
        db.execSQL("CREATE TABLE IF NOT EXISTS chromium_nodes(local_id INTEGER PRIMARY KEY, " +
            "revision INTEGER NOT NULL, node_id INTEGER UNIQUE NOT NULL, url TEXT NOT NULL)")
        val local = mutableListOf<SavedBookmark>()
        db.rawQuery(LibraryRows.bookmarks + " ORDER BY id", null).use { cursor ->
            while (cursor.moveToNext()) local.add(LibraryRows.bookmark(cursor) ?: return@access null)
        }
        val pairs = mutableListOf<BookmarkPair>()
        db.rawQuery("SELECT local_id, revision, node_id, url FROM chromium_nodes", null).use { cursor ->
            while (cursor.moveToNext()) pairs.add(BookmarkPair(cursor.getLong(0), cursor.getLong(1),
                cursor.getLong(2), cursor.getString(3)))
        }
        val edits = BookmarkExchange.plan(local, tree, pairs, unavailable, observed)
        if (!current()) return@access null
        db.beginTransaction()
        try {
            for ((before, peer) in edits.toLocal) {
                if (peer == null) {
                    db.delete("bookmarks", "id=?", arrayOf(requireNotNull(before).id.toString()))
                    continue
                }
                val item = peer.value
                val revision = (before?.revision ?: 0L) + 1
                val id = if (before == null) {
                    db.compileStatement("INSERT INTO bookmarks(revision,url,title,folder) VALUES(1,?,?,?)").use {
                        it.bindString(1, item.url)
                        it.bindString(2, item.title)
                        it.bindString(3, item.folder)
                        it.executeInsert()
                    }
                } else {
                    db.execSQL("UPDATE bookmarks SET revision=?,url=?,title=?,folder=? WHERE id=?",
                        arrayOf<Any>(revision, item.url, item.title, item.folder, before.id))
                    before.id
                }
                db.link(id, revision, peer.node, item.url)
            }
            // Keep delete requests until the engine confirms them, including after process death.
            val keep = edits.toTree.filter { it.value == null }.mapTo(hashSetOf()) { it.local }
            val live = local.mapTo(hashSetOf()) { it.id }
            val removed = edits.toLocal.filter { it.peer == null }.mapTo(hashSetOf()) { it.current?.id }
            for (p in pairs) if ((p.local !in live || p.local in removed) && p.local !in keep)
                db.delete("chromium_nodes", "local_id=?", arrayOf(p.local.toString()))
            if (!current()) return@access null
            db.setTransactionSuccessful()
            edits
        } finally { db.endTransaction() }
    }

suspend fun LocalBookmarks.acknowledge(changes: List<Pair<TreeWrite, Long>>) = access { db ->
    db.beginTransaction()
    try {
        for ((write, node) in changes) {
            val value = write.value
            if (value == null) {
                db.delete("chromium_nodes", "local_id=? AND node_id=?",
                    arrayOf(write.local.toString(), node.toString()))
            } else {
                db.link(write.local, write.revision, node, value.url)
            }
        }
        db.setTransactionSuccessful()
    } finally { db.endTransaction() }
}
