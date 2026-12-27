package silverpoetry.rainium.documents

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.net.Uri
import android.os.CancellationSignal
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.SharedMemory
import android.provider.OpenableColumns
import androidx.annotation.RequiresApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/** Access granted by ACTION_OPEN_DOCUMENT or an app-owned completed download. No persistent grant. */
class DocumentSource(val uri: Uri, val name: String, val kind: DocumentKind, val mime: String) {
    init { require(uri.scheme == "content" && !uri.authority.isNullOrBlank()) }
    override fun toString() = "DocumentSource($kind)"

    companion object {
        fun identify(uri: Uri, name: String, mime: String?): DocumentSource? {
            if (uri.scheme != "content" || uri.authority.isNullOrBlank()) return null
            val clean = name.replace(Regex("[\\p{Cc}\\p{Cf}]"), "").trim().take(240).ifBlank { "文档" }
            val kind = DocumentPolicy.kind(clean, mime) ?: return null
            val fallback = when (kind) {
                DocumentKind.PDF -> "application/pdf"
                DocumentKind.IMAGE -> "image/*"
                DocumentKind.TEXT -> "text/plain"
            }
            return DocumentSource(uri, clean, kind, mime?.takeUnless { it == "application/octet-stream" } ?: fallback)
        }

        suspend fun selected(context: Context, uri: Uri): DocumentSource? = withContext(Dispatchers.IO) {
            if (uri.scheme != "content" || uri.authority.isNullOrBlank()) return@withContext null
            val resolver = context.contentResolver
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst() && it.columnCount != 0) it.getString(0) else null
            }
            identify(uri, name.orEmpty(), resolver.getType(uri))
        }
    }
}

sealed interface DocumentBody {
    class Text(val parts: List<String>) : DocumentBody
    class Pages(val count: Int) : DocumentBody
}

/**
 * Own before calling open() and close even if the opening coroutine gets cancelled.
 * The file has no directory entry while bytes are copied. The isolated renderer only gets a
 * read-only descriptor, so neither the provider nor a network endpoint is visible to it.
 */
@RequiresApi(29)
class DocumentReader(context: Context, private val source: DocumentSource) : AutoCloseable {
    private val app = context.applicationContext
    private val closed = AtomicBoolean()
    private val cancellation = CancellationSignal()
    private val guard = Mutex()
    private val renderer = CompletableDeferred<IDocumentRenderer>()
    private var pages = 0
    private var opened = false
    private var bound = false
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            if (!closed.get()) renderer.complete(IDocumentRenderer.Stub.asInterface(binder))
        }
        override fun onServiceDisconnected(name: ComponentName) { unavailable() }
        override fun onBindingDied(name: ComponentName) { unavailable() }
        override fun onNullBinding(name: ComponentName) { unavailable() }
        private fun unavailable() {
            renderer.completeExceptionally(IOException("文档服务不可用"))
            close()
        }
    }

    @Synchronized private fun bind() {
        check(!closed.get())
        val instance = "document" + UUID.randomUUID().toString().replace("-", "")
        bound = app.bindIsolatedService(Intent(app, DocumentService::class.java), Context.BIND_AUTO_CREATE,
            instance, app.mainExecutor, connection)
        if (!bound) throw IOException("无法启动文档服务")
    }

    suspend fun open(): DocumentBody = withContext(Dispatchers.IO) {
        guard.withLock {
            check(!opened && !closed.get())
            opened = true
            val coroutine = currentCoroutineContext()
            val cancel = {
                coroutine.ensureActive()
                cancellation.throwIfCanceled()
            }
            val input = app.contentResolver.openAssetFileDescriptor(source.uri, "r", cancellation)
                ?: throw IOException("无法读取文件")
            input.use { grant ->
                val isText = source.kind == DocumentKind.TEXT
                val limit = if (isText) DocumentPolicy.MAX_TEXT else DocumentPolicy.MAX_DOCUMENT
                if (grant.length > limit) throw IOException("文件过大")
                grant.createInputStream().use { stream ->
                    if (isText) return@withLock DocumentBody.Text(DocumentPolicy.text(stream, cancel))
                    bind()
                    val temp = File.createTempFile("preview-", ".bin", app.cacheDir)
                    try {
                        ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY).use { readOnly ->
                            temp.outputStream().use { out ->
                                if (!temp.delete()) throw IOException("无法保护临时文件")
                                DocumentPolicy.copy(stream, out, limit, cancel)
                            }
                            val service = withTimeoutOrNull(9000L) { renderer.await() }
                                ?: throw IOException("文档服务连接超时")
                            cancel()
                            pages = service.open(readOnly, source.kind == DocumentKind.PDF)
                            if (pages !in 1..10000) throw IOException("文件格式不受支持或已加密")
                            DocumentBody.Pages(pages)
                        }
                    } finally {
                        if (temp.exists()) temp.delete()
                    }
                }
            }
        }
    }

    suspend fun render(page: Int, edge: Int, scale: Float = 1f): Bitmap = withContext(Dispatchers.IO) {
        guard.withLock {
            check(!closed.get() && page in 0 until pages)
            val service = renderer.await()
            val size = PageSize.unpack(service.dimensions(page)).fit(edge, scale)
            currentCoroutineContext().ensureActive()
            SharedMemory.create("Preview", size.pixels.toInt() * 4).use { pixels ->
                if (!service.draw(page, size.width, size.height, pixels)) throw IOException("此页无法显示")
                currentCoroutineContext().ensureActive()
                val buffer = pixels.mapReadOnly()
                try {
                    Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888).also {
                        it.copyPixelsFromBuffer(buffer)
                    }
                } finally { SharedMemory.unmap(buffer) }
            }
        }
    }

    @Synchronized override fun close() {
        if (!closed.compareAndSet(false, true)) return
        cancellation.cancel()
        renderer.cancel()
        if (bound) {
            bound = false
            app.unbindService(connection)
        }
    }
}
