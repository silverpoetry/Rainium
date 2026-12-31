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

    data class Choices(val selected: DownloadFolder, val entries: List<DownloadFolder>)

    fun read(): Choices {
        val values = prefs.all
        val list = (values["locations"] as? Set<*>).orEmpty().mapNotNull { (it as? String)?.let(DownloadFolder::parse) }
            .filterNot { it == DownloadFolder.ROOT }.distinct().sortedBy { it.child }
        val selection = selected(values)
        return Choices(selection, listOf(DownloadFolder.ROOT) + list)
    }

    /** Caller owns its IO dispatcher. Removing a shortcut never removes a directory or a file. */
    fun select(folder: DownloadFolder): Choices = synchronized(DownloadFolders::class.java) {
        val known = read().entries.drop(1).mapTo(linkedSetOf()) { it.child }
        if (folder != DownloadFolder.ROOT) known.add(folder.child)
        require(known.size <= 32)
        check(prefs.edit().putStringSet("locations", known).putString("selected", folder.child).commit())
        read()
    }

    fun forget(folder: DownloadFolder): Choices = synchronized(DownloadFolders::class.java) {
        val choices = read()
        require(folder != DownloadFolder.ROOT && folder != choices.selected)
        val locations = choices.entries.drop(1).filterNot { it == folder }.mapTo(linkedSetOf()) { it.child }
        check(prefs.edit().putStringSet("locations", locations).commit())
        read()
    }

    /** Reset local download preferences. Never open or modify anything in the selected folder. */
    fun reset() = synchronized(DownloadFolders::class.java) {
        check(prefs.edit().remove("locations").remove("selected").remove(DownloadTarget.KEY)
            .remove(CONFIRM_TYPES).remove("confirm-apk").commit())
        check(read() == Choices(DownloadFolder.ROOT, listOf(DownloadFolder.ROOT)))
    }

    companion object {
        private const val CONFIRM_TYPES = "confirm-file-types"

        /** Never send a download to a directory the picker cannot show. Use the same
         * atomic snapshot for both lookups without sorting folders in Chromium callbacks. */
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
