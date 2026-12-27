package silverpoetry.rainium.downloads

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException

/** An older installation still owns the public files. A separate, user-chosen read grant
 * can be linked to a receipt. It cannot grant deletion or overwrite rights. IO thread only. */
internal class PreviousDownloads(private val app: Context) {
    private val directory get() = File(app.noBackupFilesDir, "previous-downloads")
    private val resolver get() = app.contentResolver
    private val grants by lazy { app.getSharedPreferences("download-documents", Context.MODE_PRIVATE) }

    private fun record(id: Long) = File(directory, "$id.dl")
    private fun read(id: Long): DownloadReceipt? {
        val file = record(id)
        if (!file.isFile || file.length() !in 1L..DownloadReceipt.MAX_RECORD.toLong()) return null
        return try { DownloadReceipt.parse(id, file.readText()) } catch (_: IOException) { null }
    }

    private fun link(id: Long): Uri? {
        val raw = try { grants.getString(id.toString(), null) } catch (_: ClassCastException) { null }
        return raw?.let(Uri::parse)?.takeIf { it.scheme == "content" && !it.authority.isNullOrBlank() }
    }

    private fun owns(uri: Uri): Boolean = try { grants.getBoolean("taken:$uri", false) }
        catch (_: ClassCastException) { false }

    fun list(): List<Transfer> {
        val names = directory.list() ?: return emptyList()
        if (names.isEmpty()) return emptyList()
        val readable = try {
            resolver.persistedUriPermissions.filter { it.isReadPermission }.mapTo(hashSetOf()) { it.uri }
        } catch (_: SecurityException) { emptySet() }
        return names.mapNotNull { name ->
            if (!name.endsWith(".dl")) return@mapNotNull null
            val id = name.dropLast(3).toLongOrNull()?.takeIf { it > 0 && name == "$it.dl" } ?: return@mapNotNull null
            read(id)?.row(link(id) in readable)
        }
    }

    private fun selected(item: Transfer): DownloadReceipt {
        val id = (item.key as TransferKey.Previous).id
        return checkNotNull(read(id)).also { check(it.row(false).matchesForRemoval(item)) }
    }

    private fun describes(file: DownloadReceipt, uri: Uri): Boolean {
        if (uri.scheme != "content" || uri.authority.isNullOrBlank() ||
            uri.authority?.substringAfterLast('@')?.startsWith(app.packageName + ".") == true) return false
        return resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
            val name = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val length = it.getColumnIndex(OpenableColumns.SIZE)
            name >= 0 && it.moveToFirst() && it.getString(name) == file.name &&
                (length < 0 || it.isNull(length) || it.getLong(length) == file.size)
        } == true
    }

    fun access(key: TransferKey.Previous): Pair<Uri, String> {
        val item = checkNotNull(read(key.id))
        val uri = checkNotNull(link(key.id))
        check(describes(item, uri))
        return uri to (resolver.getType(uri) ?: "application/octet-stream")
    }

    fun connect(item: Transfer, source: Uri, checkActive: () -> Unit): Boolean {
        val file = selected(item)
        if (!describes(file, source)) return false
        val match = checkNotNull(resolver.openInputStream(source)).use { file.matches(it, checkActive) }
        if (!match) return false
        checkActive()
        synchronized(lock) {
            selected(item)
            val previous = link(file.id)
            val owned = owns(source)
            val existing = resolver.persistedUriPermissions.any { it.uri == source && it.isReadPermission }
            if (!existing) resolver.takePersistableUriPermission(source, READ)
            try {
                check(resolver.persistedUriPermissions.any { it.uri == source && it.isReadPermission })
                val edit = grants.edit().putString(file.id.toString(), source.toString())
                if (owned || !existing) edit.putBoolean("taken:$source", true)
                check(edit.commit())
            } catch (problem: RuntimeException) {
                if (!existing) release(source)
                throw problem
            }
            if (previous != null && previous != source) releaseIfUnused(previous)
        }
        return true
    }

    fun remove(item: Transfer, keepRecord: Boolean) = synchronized(lock) {
        val file = selected(item)
        val current = link(file.id)
        if (current != null) {
            check(grants.edit().remove(file.id.toString()).commit())
            releaseIfUnused(current)
        }
        if (!keepRecord) check(record(file.id).delete())
    }

    private fun releaseIfUnused(uri: Uri) {
        if (!owns(uri) || grants.all.values.contains(uri.toString())) return
        release(uri)
        check(grants.edit().remove("taken:$uri").commit())
    }

    private fun release(uri: Uri) {
        try { resolver.releasePersistableUriPermission(uri, READ) }
        catch (_: SecurityException) { /* Another revoke or file removal has already invalidated it. */ }
    }

    private companion object {
        val lock = Any()
        const val READ = Intent.FLAG_GRANT_READ_URI_PERMISSION
    }
}
