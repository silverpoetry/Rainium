package silverpoetry.rainium.platform

import android.content.Context
import silverpoetry.rainium.browser.DownloadFolder

/** No broad filesystem permissions. Download preferences stay on this device. */
class DownloadFolders(context: Context) {
    private val app = context.applicationContext
    private val prefs by lazy { app.getSharedPreferences("download-folders", Context.MODE_PRIVATE) }

    var confirmFileTypes: Boolean
        get() = try {
            // Preserve the choice made in the APK-only development build.
            prefs.getBoolean(if (prefs.contains(CONFIRM_TYPES)) CONFIRM_TYPES else "confirm-apk", false)
        } catch (_: ClassCastException) {
            true
        } catch (_: IllegalStateException) {
            true
        } catch (_: SecurityException) {
            true
        }
        set(value) { prefs.edit().putBoolean(CONFIRM_TYPES, value).remove("confirm-apk").apply() }

    /** Store one destination. Accept the active path from older versions without rebuilding
     * their shortcut list. Selecting a different path never moves or deletes existing files. */
    fun select(folder: DownloadFolder) = synchronized(DownloadFolders::class.java) {
        val known = if (folder == DownloadFolder.ROOT) emptySet() else setOf(folder.child)
        // Keep the paired keys readable by existing Chromium consumers and older builds.
        check(prefs.edit().putStringSet("locations", known).putString("selected", folder.child).commit())
    }

    /** Reset local download preferences. Never open or modify anything in the selected folder. */
    fun reset() = synchronized(DownloadFolders::class.java) {
        check(prefs.edit().remove("locations").remove("selected").remove(DownloadTarget.KEY)
            .remove(CONFIRM_TYPES).remove("confirm-apk").commit())
        check(current(app) == DownloadFolder.ROOT)
    }

    companion object {
        private const val CONFIRM_TYPES = "confirm-file-types"

        /** Validate the saved destination against the same preference snapshot. */
        private fun selected(values: Map<String, *>): DownloadFolder {
            val folder = values["selected"] as? String ?: return DownloadFolder.ROOT
            val known = values["locations"] as? Set<*> ?: return DownloadFolder.ROOT
            if (folder !in known) return DownloadFolder.ROOT
            return DownloadFolder.parse(folder) ?: DownloadFolder.ROOT
        }

        @JvmStatic fun current(context: Context): DownloadFolder = try {
            selected(context.applicationContext.getSharedPreferences("download-folders", Context.MODE_PRIVATE).all)
        } catch (_: IllegalStateException) { DownloadFolder.ROOT }
          catch (_: SecurityException) { DownloadFolder.ROOT }
    }
}
