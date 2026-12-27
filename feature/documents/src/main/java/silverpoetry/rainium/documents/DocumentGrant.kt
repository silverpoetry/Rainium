package silverpoetry.rainium.documents

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process

/** Narrow, read-only handoff. No extras, persistable grants or caller-supplied names. */
object DocumentGrant {
    private val authority = Regex("[A-Za-z0-9._-]{1,255}")
    private val type = Regex("[a-z0-9][a-z0-9.+-]*/[a-z0-9][a-z0-9.+-]*")

    internal fun accepts(scheme: String?, encodedAuthority: String?, path: String?, mime: String?,
                         appId: String, flags: Int, granted: Boolean): Boolean {
        if (!granted || flags and Intent.FLAG_GRANT_READ_URI_PERMISSION == 0) return false
        if (scheme != "content" || encodedAuthority == null || !authority.matches(encodedAuthority) ||
            encodedAuthority.equals(appId, true) || encodedAuthority.startsWith("$appId.", true) ||
            path.isNullOrBlank() || path.length > 8192 || path.any { it.isISOControl() }) return false
        return mime != null && mime.length <= 120 && type.matches(mime) && DocumentPolicy.kind("", mime) != null
    }

    fun readable(context: Context, intent: Intent): Boolean {
        val uri = intent.data ?: return false
        if (intent.action != Intent.ACTION_VIEW || uri.scheme != "content" || !uri.isHierarchical ||
            uri.toString().length > 8192 || intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION == 0) return false
        // Explicit grant only. Don't substitute a broader permission held by the browser.
        val granted = context.checkUriPermission(uri, Process.myPid(), Process.myUid(),
            Intent.FLAG_GRANT_READ_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED
        return accepts(uri.scheme, uri.encodedAuthority, uri.path, intent.type, context.packageName, intent.flags, granted)
    }
}
