package silverpoetry.rainium.window

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import silverpoetry.rainium.documents.DocumentSource
import silverpoetry.rainium.downloads.AndroidDownloads

/** Only a user action can grant access. The recipient gets one read-only content URI. */
internal fun Context.chooseFileReader(intent: Intent, privateMode: Boolean = false, explicitChoice: Boolean = true) {
    require(intent.action == Intent.ACTION_VIEW && intent.data?.scheme == "content")
    val view = Intent(Intent.ACTION_VIEW).setDataAndType(intent.data, intent.type)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // Let Android resolve the MIME type, default reader and Once/Always choice.
    // Avoid returning to the same viewer if Rainium is itself the default.
    if (!explicitChoice && !privateMode && view.resolveActivity(packageManager)?.packageName != packageName) {
        startActivity(view)
        return
    }
    // An explicit “Open with” or a private file always asks for a recipient, even with a default.
    val chooser = Intent.createChooser(view, if (privateMode) "其他应用可能保留打开记录" else "打开方式")
    val localReaders = packageManager.queryIntentActivities(
        Intent(view).setPackage(packageName), PackageManager.MATCH_DEFAULT_ONLY
    ).map { ComponentName(it.activityInfo.packageName, it.activityInfo.name) }
    if (localReaders.isNotEmpty()) {
        chooser.putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, localReaders.toTypedArray())
    }
    startActivity(chooser)
}

internal fun Context.openDownloadedFile(name: String, intent: Intent, choose: Boolean,
    privateMode: Boolean = false, preview: (DocumentSource) -> Unit) {
    val file = intent.data?.takeUnless { choose || requiresExternalViewer(name) }
        ?.let { DocumentSource.identify(it, name, intent.type) }
    if (file != null) preview(file) else chooseFileReader(intent, privateMode, explicitChoice = choose)
}

/** Recheck publication and ownership at tap time, even on a cold notification start. */
suspend fun BrowserActions.openPublishedFile(context: Context, id: Long, choose: Boolean,
    expectedName: String? = null, current: () -> Boolean) {
    val (name, intent) = withContext(Dispatchers.IO) { AndroidDownloads(context).publishedFile(id) }
    if (!current()) return
    if (expectedName != null && name != expectedName) return showDownloads()
    if (!choose && name.endsWith(".crx", true)) {
        if (!regularPage) return showDownloads()
        val uri = intent.data ?: return showDownloads()
        val reference = withContext(Dispatchers.IO) {
            val item = AndroidDownloads(context).list().firstOrNull {
                it.key == silverpoetry.rainium.downloads.TransferKey.Published(id)
            } ?: return@withContext null
            silverpoetry.rainium.browser.TransferReference.Saved(id, item.length.coerceAtLeast(0))
        } ?: return showDownloads()
        if (!current() || !regularPage) return
        val store = context.applicationContext as? silverpoetry.rainium.platform.ExtensionStore
        installLocalExtension(context, uri, store?.packages?.expectedId(reference))?.let {
            android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_LONG).show()
        }
    } else context.openDownloadedFile(name, intent, choose) { previewDownload(it) }
    if (downloaded == id) dismissDownload()
}
