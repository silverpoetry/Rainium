package silverpoetry.rainium.downloads

import android.app.Activity
import android.app.Instrumentation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import java.util.UUID

/** Exercise scoped storage without disabling any service on the device.
 * The only files this test touches are its own newly inserted fixtures. */
class DownloadCheck : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        if (Build.VERSION.SDK_INT >= 29 && targetContext.packageName.endsWith(".test")) start()
        else finish(Activity.RESULT_CANCELED, Bundle())
    }

    override fun onStart() {
        val isolated = object : ContextWrapper(targetContext) {
            override fun getApplicationContext(): Context = this
            override fun getSystemService(name: String): Any? {
                if (name == Context.DOWNLOAD_SERVICE) throw SecurityException("Test provider offline")
                return super.getSystemService(name)
            }
        }
        val downloads = AndroidDownloads(isolated)
        val resolver = isolated.contentResolver
        fun fixture(checkFile: (Transfer) -> Unit) {
            val name = "rainium-check-" + UUID.randomUUID() + ".txt"
            val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }))
            try {
                checkNotNull(resolver.openOutputStream(uri)).use { it.write("test".toByteArray()) }
                check(resolver.update(uri, ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }, null, null) == 1)
                val key = TransferKey.Published(ContentUris.parseId(uri))
                val snapshot = downloads.snapshot(emptyList())
                check(snapshot.unavailable == listOf("系统下载"))
                val file = snapshot.rows.single { it.key == key && it.name == name }
                check(downloads.publishedFile(key.id).name == name)
                check(downloads.shareIntent(key).type == "text/plain")
                checkFile(file)
                check(downloads.snapshot(listOf(file)).rows.none { it.key == key })
            } finally {
                resolver.delete(uri, "_display_name=?", arrayOf(name))
            }
        }
        fixture { file ->
            val offline = file.copy(key = TransferKey.SystemJob((file.key as TransferKey.Published).id))
            val failures = downloads.removeSelected(listOf(offline, file), deleteFiles = false)
            check(failures == setOf(offline.key))
            check(downloads.openIntent(file.key).data != null)
        }
        fixture { file ->
            check(downloads.removeSelected(listOf(file.copy(name = "changed")), true) == setOf(file.key))
            check(downloads.openIntent(file.key).data != null)
            downloads.delete(file)
            check(runCatching { downloads.openIntent(file.key) }.isFailure)
        }
        fixture { file -> check(downloads.removeSelected(listOf(file), true).isEmpty()) }
        finish(Activity.RESULT_OK, Bundle().apply {
            putString("downloads", "offline,open,share,mixed,hide,stale,single-delete,batch-delete")
        })
    }
}
