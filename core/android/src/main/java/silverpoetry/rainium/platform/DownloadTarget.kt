package silverpoetry.rainium.platform

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import silverpoetry.rainium.address.WebAddress

/** Store only the chosen component and intent type. Each handoff rechecks the
 * recipient and sends the URL without cookies, referrer or browser metadata. */
sealed class DownloadTarget {
    data object Rainium : DownloadTarget()
    data object System : DownloadTarget()
    data class App(val component: ComponentName, val view: Boolean) : DownloadTarget() {
        fun displayName(context: Context): String? {
            val manager = context.packageManager
            return try {
                val activity = manager.getActivityInfo(component, 0)
                if (!activity.exported || !activity.enabled) null else label(activity, manager)
            } catch (_: PackageManager.NameNotFoundException) {
                null
            } catch (_: SecurityException) {
                null
            }
        }

        fun send(context: Context, address: WebAddress): Boolean {
            val manager = context.packageManager
            // Recheck the exported activity. The app can disappear while a dialog is open.
            return try {
                if (component.packageName == context.packageName) return false
                val intent = if (view) viewIntent(address.value)
                    else shareIntent().putExtra(Intent.EXTRA_TEXT, address.value)
                val offered = manager.queryIntentActivities(intent.setPackage(component.packageName),
                    PackageManager.GET_RESOLVED_FILTER).firstOrNull {
                    val activity = it.activityInfo
                    acceptsLinks(it) && activity.exported && activity.enabled &&
                        activity.name == component.className &&
                        activity.packageName == component.packageName
                }
                if (offered == null) return false
                context.startActivity(intent.setComponent(component))
                // Dispatch already succeeded. A receipt failure must never resubmit the URL.
                runCatching {
                    val host = Uri.parse(address.value).host.orEmpty()
                    DownloadHandoffs.record(context, host, label(offered.activityInfo, manager))
                }
                true
            } catch (_: android.content.ActivityNotFoundException) {
                false
            } catch (_: SecurityException) {
                false
            }
        }
    }

    data class Choice(val target: App, val name: String)

    fun save(context: Context) {
        val key = when (this) {
            Rainium -> null
            System -> "system"
            is App -> (if (view) "view:" else "send:") + component.flattenToString()
        }
        preferences(context).edit().putString(KEY, key).apply()
    }

    companion object {
        internal const val KEY = "download-handler"
        private fun preferences(context: Context) =
            context.applicationContext.getSharedPreferences("download-folders", Context.MODE_PRIVATE)

        fun preferred(context: Context): DownloadTarget {
            val saved = preferences(context).getString(KEY, null) ?: return Rainium
            if (saved == "system") return System
            val route = saved.substringBefore(':')
            if (route != "view" && route != "send") return Rainium
            val component = ComponentName.unflattenFromString(saved.substringAfter(':')) ?: return Rainium
            return if (component.packageName == context.packageName) Rainium else App(component, route == "view")
        }

        private fun viewIntent(address: String) = Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse(address), "application/octet-stream")

        private fun shareIntent() = Intent(Intent.ACTION_SEND).setType("text/plain")

        // MATCH_DEFAULT_ONLY can hide specialized web-link handlers, and
        // ResolveInfo.isDefault can be lost when crossing the process boundary.
        private fun acceptsLinks(info: android.content.pm.ResolveInfo) =
            info.filter?.hasCategory(Intent.CATEGORY_DEFAULT) ?: info.isDefault

        private fun label(activity: android.content.pm.ActivityInfo, manager: PackageManager) =
            activity.applicationInfo.loadLabel(manager).toString().lineSequence().first()
                .filterNot { it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' }
                .trim().take(48).ifEmpty { activity.packageName }

        /** A type-specific VIEW handler takes precedence over a generic share receiver. */
        fun choices(context: Context): List<Choice> {
            val manager = context.packageManager
            val found = linkedMapOf<String, Choice>()
            for (intent in listOf(viewIntent("https://example.invalid/file"),
                viewIntent("http://example.invalid/file"), shareIntent())) {
                for (match in manager.queryIntentActivities(intent, PackageManager.GET_RESOLVED_FILTER)) {
                    if (!acceptsLinks(match)) continue
                    val activity = match.activityInfo ?: continue
                    val pkg = activity.packageName
                    if (!activity.exported || !activity.enabled || pkg == context.packageName || pkg in found ||
                        activity.permission?.let { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED } == true
                    ) continue
                    val target = App(ComponentName(pkg, activity.name), intent.action == Intent.ACTION_VIEW)
                    found[pkg] = Choice(target, label(activity, manager))
                }
            }
            return found.values.sortedWith(compareBy({ !it.target.view }, { it.name }))
        }
    }
}
