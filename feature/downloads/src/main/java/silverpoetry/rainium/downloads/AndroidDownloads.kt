package silverpoetry.rainium.downloads

import android.app.DownloadManager
import android.content.ClipData
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.URLUtil
import java.util.UUID
import silverpoetry.rainium.browser.NavigationPolicy
import silverpoetry.rainium.browser.DownloadPhase
import silverpoetry.rainium.browser.DownloadIssue
import silverpoetry.rainium.browser.WebTransfer

enum class TransferState { QUEUED, RUNNING, PAUSED, COMPLETE, FAILED }

sealed interface TransferKey {
    data class SystemJob(val id: Long) : TransferKey
    data class Published(val id: Long) : TransferKey
    /** The system still attributes these files to the previous install. Read access is opt-in. */
    data class Previous(val id: Long) : TransferKey
    data class Browser(val guid: String) : TransferKey
}

data class Transfer(
    val key: TransferKey,
    val name: String,
    val state: TransferState,
    val done: Long,
    val length: Long,
    val modifiedMillis: Long,
    val resumable: Boolean = false,
    val issue: DownloadIssue? = null,
    val rate: silverpoetry.rainium.browser.TransferRate? = null,
    val directory: String? = null,
    val connected: Boolean = false,
    val mediaId: Long? = null,
) {
    override fun toString() = "Transfer($state)"
    val active: Boolean get() = state != TransferState.COMPLETE && state != TransferState.FAILED
    val finalizing: Boolean get() = state == TransferState.RUNNING && length > 0 && done >= length
    val savingLabel: String get() = if (key is TransferKey.SystemJob) "等待系统确认保存" else "正在保存到下载目录"
    val percent: Int? get() = if (length <= 0) null else
        (100.0 * done.coerceIn(0L, length) / length).toInt()
}

/** Blocking system calls. No URLs, credentials or separate copies of the download history are stored. */
class AndroidDownloads(context: Context) {
    private val app = context.applicationContext
    private val resolver = app.contentResolver
    private val cleared by lazy { app.getSharedPreferences("cleared-transfers", Context.MODE_PRIVATE) }
    private val previous = PreviousDownloads(app)
    private val service get() = checkNotNull(app.getSystemService(DownloadManager::class.java))

    fun observePublished(changed: () -> Unit): AutoCloseable {
        if (Build.VERSION.SDK_INT < 29) return AutoCloseable {}
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) = changed()
        }
        resolver.registerContentObserver(MediaStore.Downloads.EXTERNAL_CONTENT_URI, true, observer)
        return AutoCloseable { resolver.unregisterContentObserver(observer) }
    }

    /** Only the displayed list may retain a previous provider snapshot. */
    fun snapshot(last: List<Transfer>): DownloadSnapshot {
        val missing = mutableListOf<String>()
        fun source(name: String, owns: (TransferKey) -> Boolean, query: () -> List<Transfer>): List<Transfer> =
            try { query() } catch (failure: RuntimeException) {
                if (failure is java.util.concurrent.CancellationException) throw failure
                missing += name
                last.filter { owns(it.key) }
            }
        val system = source("系统下载", { it is TransferKey.SystemJob }) { systemJobs() }
        val media = source("已保存文件", { it is TransferKey.Published }) { publishedFiles() }
        val legacy = source("旧版记录", { it is TransferKey.Previous }, previous::list)
        val skipped = cleared.all.keys
        // Deduplicate before applying hidden-row preferences, including after a refresh.
        val rows = mergeDownloads(system, media) + legacy
        return DownloadSnapshot(rows.filterNot { it.recordId() in skipped }.sortedByDescending(Transfer::modifiedMillis), missing)
    }

    private fun systemJobs(ids: List<Long>? = null): List<Transfer> = buildList {
        val query = DownloadManager.Query()
        if (ids != null) query.setFilterById(*ids.toLongArray())
        checkNotNull(service.query(query)).use { cursor ->
            // Empty vendor cursors may omit the projection entirely.
            if (!cursor.moveToFirst()) return@use
            val id = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)
            val title = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)
            val state = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
            val reason = cursor.getColumnIndex(DownloadManager.COLUMN_REASON)
            val done = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
            val size = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
            val modified = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_LAST_MODIFIED_TIMESTAMP)
            val media = runCatching { cursor.getColumnIndex("mediaprovider_uri") }.getOrDefault(-1)
            do {
                val status = when (cursor.getInt(state)) {
                    DownloadManager.STATUS_SUCCESSFUL -> TransferState.COMPLETE
                    DownloadManager.STATUS_FAILED -> TransferState.FAILED
                    DownloadManager.STATUS_RUNNING -> TransferState.RUNNING
                    DownloadManager.STATUS_PAUSED -> TransferState.PAUSED
                    else -> TransferState.QUEUED
                }
                // OEM cursors sometimes expose this optional column but deny its contents.
                val mediaId = if (media < 0) null else runCatching {
                    cursor.getString(media)?.let { Uri.parse(it).lastPathSegment?.toLongOrNull() }
                }.getOrNull()
                val reasonCode = if (reason >= 0 && (status == TransferState.FAILED || status == TransferState.PAUSED))
                    runCatching { cursor.getInt(reason) }.getOrNull() else null
                add(Transfer(TransferKey.SystemJob(cursor.getLong(id)), cursor.getString(title).orEmpty(),
                    status, cursor.getLong(done), cursor.getLong(size), cursor.getLong(modified),
                    issue = reasonCode?.let { systemIssue(status, it) }, mediaId = mediaId))
            } while (cursor.moveToNext())
        }
    }

    private fun publishedFiles(ids: List<Long>? = null): List<Transfer> = buildList {
        if (Build.VERSION.SDK_INT >= 29) {
            val fields = arrayOf("_id", "_display_name", "_size", "date_modified", "relative_path")
            val filter = if (ids == null) "" else " AND _id IN (" + ids.joinToString(",") { "?" } + ")"
            val args = arrayOf(app.packageName) + ids.orEmpty().map { it.toString() }
            checkNotNull(resolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, fields,
                "owner_package_name=? AND is_pending=0" + filter, args, null)).use { rows ->
                while (rows.moveToNext()) {
                    val id = rows.getLong(0)
                    val size = rows.getLong(2)
                    add(Transfer(TransferKey.Published(id), rows.getString(1).orEmpty(),
                        TransferState.COMPLETE, size, size, rows.getLong(3) * 1000, directory = rows.getString(4)))
                }
            }
        }
    }

    private fun readable(key: TransferKey, publication: ((String, Long) -> Unit)? = null): Pair<Uri, String> {
        val uri = when (key) {
            is TransferKey.Previous -> return previous.access(key)
            is TransferKey.SystemJob -> checkNotNull(service.getUriForDownloadedFile(key.id))
            is TransferKey.Published -> {
                if (Build.VERSION.SDK_INT < 29) error("Published downloads require API 29")
                val target = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, key.id)
                checkNotNull(resolver.query(target, arrayOf("_id", MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE),
                    "owner_package_name=? AND is_pending=0", arrayOf(app.packageName), null)).use {
                    check(it.moveToFirst())
                    publication?.invoke(fileLabel(checkNotNull(it.getString(1))), it.getLong(2))
                }
                target
            }
            is TransferKey.Browser -> error("The browser is still writing this file")
        }
        check(uri.scheme == "content")
        val type = if (key is TransferKey.SystemJob) service.getMimeTypeForDownloadedFile(key.id) else resolver.getType(uri)
        return uri to (type ?: "application/octet-stream")
    }

    fun linkPrevious(item: Transfer, source: Uri, checkActive: () -> Unit): Boolean =
        previous.connect(item, source, checkActive)

    fun unlink(item: Transfer) = previous.remove(item, keepRecord = true)

    data class PublishedFile(val name: String, val intent: Intent, val length: Long)

    /** Resolve metadata and ownership together, even on a cold notification start. */
    fun publishedFile(id: Long): PublishedFile {
        var name: String? = null
        var length = 0L
        val content = readable(TransferKey.Published(id)) { label, size ->
            name = label
            length = size
        }
        return PublishedFile(checkNotNull(name), viewIntent(content), length)
    }

    internal fun previewUri(key: TransferKey): Uri {
        require(key is TransferKey.SystemJob || key is TransferKey.Published)
        return readable(key).first
    }

    fun openIntent(key: TransferKey): Intent = viewIntent(readable(key))

    private fun viewIntent(content: Pair<Uri, String>) = Intent(Intent.ACTION_VIEW)
        .setDataAndType(content.first, content.second).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

    fun shareIntent(key: TransferKey): Intent {
        val (uri, contentType) = readable(key)
        return Intent(Intent.ACTION_SEND).apply {
            type = contentType
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri("file", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun exportIntent(item: Transfer): Intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
        type = readable(item.key).second
        addCategory(Intent.CATEGORY_OPENABLE)
        putExtra(Intent.EXTRA_TITLE, fileLabel(item.name))
    }

    /** Writes only to an explicit CREATE_DOCUMENT result, never to an arbitrary file URL. */
    fun export(item: Transfer, destination: Uri) {
        val (source, _) = readable(item.key)
        val authority = destination.authority?.substringAfterLast('@').orEmpty()
        check(destination.scheme == "content" && source != destination && authority.isNotBlank() &&
            authority != app.packageName && !authority.startsWith(app.packageName + "."))
        checkNotNull(resolver.openInputStream(source)).use { input ->
            checkNotNull(resolver.openOutputStream(destination, "w")).use { output ->
                val bytes = input.copyTo(output)
                if (item.length >= 0) check(item.length == bytes)
            }
        }
    }

    fun hide(item: Transfer) {
        check(!item.active)
        check(removeSelected(listOf(item), deleteFiles = false).isEmpty())
    }

    fun cancel(item: Transfer) {
        check(item.active && item.key is TransferKey.SystemJob)
        check(removeSelected(listOf(item), deleteFiles = false).isEmpty())
    }

    fun delete(item: Transfer) {
        check(item.state == TransferState.COMPLETE && item.key !is TransferKey.Previous)
        check(removeSelected(listOf(item), deleteFiles = true).isEmpty())
    }

    private fun remove(job: TransferKey.SystemJob) { check(service.remove(job.id) == 1) }

    /** Never store a link on the transfer row. Query only the calling package's selected job. */
    fun links(item: Transfer): silverpoetry.rainium.browser.DownloadLinks? {
        val key = item.key as? TransferKey.SystemJob ?: return null
        return service.query(DownloadManager.Query().setFilterById(key.id))?.use { row ->
            if (!row.moveToFirst() || row.getString(row.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)) != item.name)
                return null
            val address = row.getString(row.getColumnIndexOrThrow(DownloadManager.COLUMN_URI))
            silverpoetry.rainium.browser.DownloadLinks.resolve(address, null, null)
        }
    }

    /** Fetch the source only on the explicit Retry command. Never retain signed URLs in a row. */
    fun retryAddress(item: Transfer): String {
        val key = item.key as? TransferKey.SystemJob ?: error("No system task")
        check(item.state == TransferState.FAILED)
        checkNotNull(service.query(DownloadManager.Query().setFilterById(key.id))).use { row ->
            check(row.moveToFirst() && row.getInt(row.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) ==
                DownloadManager.STATUS_FAILED)
            check(row.getLong(row.getColumnIndexOrThrow(DownloadManager.COLUMN_LAST_MODIFIED_TIMESTAMP)) ==
                item.modifiedMillis)
            val link = checkNotNull(row.getString(row.getColumnIndexOrThrow(DownloadManager.COLUMN_URI)))
            return checkNotNull(NavigationPolicy.WEB.resolve(link)) { "No HTTP download source" }.value
        }
    }

    /** A failed source cannot authorize a deletion or block unrelated transfers. */
    fun removeSelected(items: List<Transfer>, deleteFiles: Boolean): Set<TransferKey> {
        val selection = TransferSelection(items)
        require(selection.items.none { it.key is TransferKey.Browser })
        val current = selection.verifiedKeys(::systemJobs, ::publishedFiles, previous::list)
        val failed = linkedSetOf<TransferKey>()
        val hide = mutableListOf<Transfer>()
        for (item in selection.items) {
            if (item.key !in current || cleared.contains(item.recordId())) {
                failed += item.key
                continue
            }
            try {
                when {
                    item.key is TransferKey.Previous -> previous.remove(item, keepRecord = false)
                    item.active -> cancelCurrent(item.key as TransferKey.SystemJob)
                    item.state == TransferState.COMPLETE && deleteFiles -> deleteCurrent(item)
                    else -> hide.add(item)
                }
            } catch (cancelled: java.util.concurrent.CancellationException) {
                throw cancelled
            } catch (_: RuntimeException) {
                failed += item.key
            }
        }
        if (hide.isNotEmpty()) {
            val stored = try {
                val changes = cleared.edit()
                for (item in hide) changes.putBoolean(item.recordId(), true)
                // Off the UI thread. A successful removal must mean the entire batch was stored.
                check(changes.commit())
                true
            } catch (_: RuntimeException) { false }
            if (!stored) hide.mapTo(failed) { it.key }
        }
        return failed
    }

    private fun cancelCurrent(key: TransferKey.SystemJob) {
        checkNotNull(service.query(DownloadManager.Query().setFilterById(key.id))).use { row ->
            check(row.moveToFirst())
            val status = row.getInt(row.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            check(status == DownloadManager.STATUS_PENDING || status == DownloadManager.STATUS_PAUSED ||
                status == DownloadManager.STATUS_RUNNING)
        }
        remove(key)
    }

    private fun deleteCurrent(item: Transfer) {
        when (val key = item.key) {
            is TransferKey.Browser -> error("Active download")
            is TransferKey.Previous -> error("The original is never removed")
            is TransferKey.SystemJob -> remove(key)
            is TransferKey.Published -> {
                val (uri, _) = readable(key)
                check(resolver.delete(uri,
                    "owner_package_name=? AND is_pending=0 AND _display_name=? AND _size=? AND date_modified=?",
                    arrayOf(app.packageName, item.name, item.length.toString(), (item.modifiedMillis / 1000).toString())) == 1)
            }
        }
    }

    fun add(address: String, folder: silverpoetry.rainium.browser.DownloadFolder? = null): TransferKey.SystemJob {
        val endpoint = requireNotNull(NavigationPolicy.WEB.resolve(address))
        val name = fileLabel(URLUtil.guessFileName(endpoint.value, null, null))
        val request = DownloadManager.Request(Uri.parse(endpoint.value))
            .setTitle(name)
            .apply {
                if (folder == null || Build.VERSION.SDK_INT < 29)
                    setDestinationInExternalFilesDir(app, Environment.DIRECTORY_DOWNLOADS, "${UUID.randomUUID()}-$name")
                else setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS,
                    if (folder.child.isEmpty()) name else folder.child + "/" + name)
            }
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        val id = service.enqueue(request)
        check(id > 0)
        return TransferKey.SystemJob(id)
    }
}

fun WebTransfer.row() = Transfer(
    TransferKey.Browser(id), fileLabel(name),
    when (phase) {
        DownloadPhase.RUNNING -> TransferState.RUNNING
        DownloadPhase.PAUSED -> TransferState.PAUSED
        DownloadPhase.INTERRUPTED -> TransferState.FAILED
    },
    received, total, created, canResume, issue, rate, mediaId = mediaId,
)

internal fun systemIssue(state: TransferState, reason: Int): DownloadIssue? = when (state) {
    TransferState.PAUSED -> when (reason) {
        DownloadManager.PAUSED_QUEUED_FOR_WIFI -> DownloadIssue.WAITING_WIFI
        DownloadManager.PAUSED_WAITING_FOR_NETWORK -> DownloadIssue.NETWORK
        DownloadManager.PAUSED_WAITING_TO_RETRY -> DownloadIssue.RETRYING
        else -> null
    }
    TransferState.FAILED -> when (reason) {
        DownloadManager.ERROR_INSUFFICIENT_SPACE -> DownloadIssue.STORAGE_FULL
        DownloadManager.ERROR_DEVICE_NOT_FOUND, DownloadManager.ERROR_FILE_ERROR -> DownloadIssue.PERMISSION
        DownloadManager.ERROR_CANNOT_RESUME -> DownloadIssue.NO_RANGE
        DownloadManager.ERROR_FILE_ALREADY_EXISTS -> DownloadIssue.NAME
        DownloadManager.ERROR_TOO_MANY_REDIRECTS -> DownloadIssue.REDIRECT
        DownloadManager.ERROR_HTTP_DATA_ERROR -> DownloadIssue.NETWORK
        401, 403 -> DownloadIssue.ACCOUNT
        408, 504 -> DownloadIssue.TIMEOUT
        in 400..599 -> DownloadIssue.SERVER
        else -> null
    }
    else -> null
}

internal fun Transfer.recordId(): String = when (val owner = key) {
    is TransferKey.Previous -> "r.${owner.id}.$modifiedMillis"
    is TransferKey.Published -> "p.${owner.id}.$modifiedMillis"
    is TransferKey.SystemJob -> "s.${owner.id}.$modifiedMillis"
    is TransferKey.Browser -> error("Session-only entry")
}

/** Do not let a remote name hide an executable extension or become a relative path. */
fun fileLabel(raw: String): String {
    val safe = raw.substringAfterLast('/').substringAfterLast('\\')
        .filterNot { it.isISOControl() || it.category == CharCategory.FORMAT }
        .trim().trim('.').ifBlank { "下载文件" }
    if (safe.length <= 120 && safe.toByteArray().size <= 200) return safe
    // Reserve room for a generated identifier and a collision suffix even for four-byte code points.
    val count = safe.codePointCount(0, safe.length)
    return safe.substring(0, safe.offsetByCodePoints(0, 30)) + "…" +
        safe.substring(safe.offsetByCodePoints(0, count - 18))
}
