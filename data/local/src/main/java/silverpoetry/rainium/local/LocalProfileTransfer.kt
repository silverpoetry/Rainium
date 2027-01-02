package silverpoetry.rainium.local

import android.content.Context
import android.content.SharedPreferences
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.platform.decodeWallpaper
import java.io.*
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/** This service has no network or Chromium dependencies. Its IO entry points
 * receive already-authorized streams; it never keeps a provider URI. */
class LocalProfileTransfer(
    context: Context,
    private val root: File,
    private val bookmarks: LocalBookmarks,
    private val history: LocalHistory,
    private val options: SharedPreferences,
    catalogRoot: File = context.noBackupFilesDir,
) : ProfileTransfer, SettingsReset {
    private val folders = silverpoetry.rainium.platform.DownloadFolders(context)
    private val staging = File(context.cacheDir, "profile-staging")
    private val recovery = RestorePoint(root, catalogRoot, options)
    private val home = FileHome(root)
    private val bars = FileToolbar(root)
    private val catalog = FileCatalog(catalogRoot)
    private val icons = FileEngineIcons(catalogRoot)

    override fun reset(group: ResetGroup) {
        when (group) {
            ResetGroup.APPEARANCE, ResetGroup.WEB, ResetGroup.VIDEO -> {
                val keys = BrowserOption.entries.filter { it.resetGroup == group }
                val change = options.edit()
                keys.forEach { change.remove(it.key) }
                if (group == ResetGroup.APPEARANCE) change.remove(GlassSoftness.KEY)
                if (group == ResetGroup.WEB) change.remove(StartPage.KEY)
                    .remove(silverpoetry.rainium.browser.PageReading.MANUAL_ZOOM)
                    .remove(BrowserOption.ACTIVE_PRIVATE_KEY)
                if (group == ResetGroup.VIDEO) {
                    change.remove(VideoPreferences.HOLD_RATE).remove(VideoPreferences.TOOLS)
                        .remove(VideoPreferences.INLINE_TOOLS).remove(VideoPreferences.TRANSPORT)
                }
                if (!change.commit() || keys.any { options.contains(it.key) }) throw IOException("Options reset failed")
            }
            ResetGroup.TOOLBAR -> {
                bars.write(Toolbar.standard(ToolbarKind.PHONE))
                ToolbarKind.entries.forEach { check(bars.read(it) == Toolbar.standard(it)) }
            }
            ResetGroup.HOME, ResetGroup.CLOCK, ResetGroup.WALLPAPER -> home.reset(group)
            ResetGroup.SEARCH -> {
                val defaults = silverpoetry.rainium.search.SearchCatalog()
                val remaining = catalog.read().engines.filterNot { it.builtIn }
                val restored = defaults.copy(engines = defaults.engines + remaining)
                catalog.write(restored)
                check(catalog.read() == restored)
            }
            ResetGroup.DOWNLOAD -> folders.reset()
        }
    }

    private suspend fun savedBookmarks(): List<Bookmark> = bookmarks.access { db ->
        val rows = ArrayList<Bookmark>()
        var budget = 10*1024*1024
        db.rawQuery(LibraryRows.bookmarks + " ORDER BY id DESC", null).use { cursor ->
            while (cursor.moveToNext()) {
                val row = LibraryRows.bookmark(cursor)?.value ?: throw UnreadableLibrary(BackupSection.BOOKMARKS)
                budget -= row.url.length + row.title.length + row.folder.length
                if (rows.size >= ProfilePayload.BOOKMARK_LIMIT || budget < 0)
                    throw IOException("Bookmark backup exceeds budget")
                rows.add(row)
            }
        }
        rows
    }

    override suspend fun export(choices: Set<BackupSection>, output: OutputStream): TransferSummary {
        require(choices.isNotEmpty())
        val layout = if (BackupSection.HOME in choices) home.read() else null
        fun wallpaper(style: WallpaperStyle?) = style?.picture?.let {
            val file = File(root, "wallpapers/$it.jpg")
            if (!file.isFile || file.length() !in 1..9*1024*1024L) throw IOException("Missing wallpaper")
            file.readBytes()
        }
        val engines = if (BackupSection.SEARCH in choices) catalog.read() else null
        val pictures = buildMap {
            for (engine in engines?.engines.orEmpty()) {
                if (!engine.builtIn) icons.read(engine)?.let { put(engine.id, it) }
            }
        }
        val snapshot = ProfilePayload(
            bookmarks = if (BackupSection.BOOKMARKS in choices) savedBookmarks() else null,
            history = if (BackupSection.HISTORY in choices) history.completeHistory() else null,
            home = layout, wallpaper = wallpaper(layout?.style?.regular),
            privateWallpaper = wallpaper(layout?.style?.incognito),
            shortcuts = layout?.pictureKeys.orEmpty().associateWith { key ->
                home.shortcut(ShortcutIcon.Picture(key)) ?: throw IOException("Missing shortcut picture")
            },
            bars = if (BackupSection.TOOLBARS in choices) ToolbarKind.entries.map(bars::read) else null,
            search = engines, icons = pictures,
            options = if (BackupSection.OPTIONS in choices) readOptions() else null,
        )
        val encoded = snapshot.encode()
        // Refuse to produce a file this same schema cannot read back.
        ProfilePayload.decode(encoded)
        TransferZip.write(output, encoded)
        return TransferSummary(snapshot.describe())
    }

    private fun readOptions() = SavedOptions.snapshot(options.all)

    override suspend fun preview(input: InputStream): ImportPlan {
        val snapshot = ProfilePayload.decode(TransferZip.read(input, staging))
        val current = if (snapshot.history == null) emptyList() else history.completeHistory()
        val info = bookmarks.access { LibraryMerge(it).preview(snapshot, current) }
        val originalHome = if (snapshot.home == null) null else home.read()
        val originalBars = snapshot.bars?.map { bars.read(it.kind) }
        val originalSearch = if (snapshot.search == null) null else catalog.read()
        val originalOptions = snapshot.options?.let { readOptions() }
        return object : ImportPlan {
            override val preview = info
            private val inProgress = AtomicBoolean()

            override suspend fun apply(choices: Set<BackupSection>): TransferSummary {
                val selected = choices.toSet()
                require(selected.isNotEmpty() && preview.sections.containsAll(selected))
                check(inProgress.compareAndSet(false, true)) { "This import has already been submitted" }
                // Validate and decode in the IO dispatcher before taking the SQLite writer lock.
                val photos = mutableMapOf<String, android.graphics.Bitmap>()
                fun imported(style: WallpaperStyle, bytes: ByteArray?): WallpaperStyle {
                    if (bytes == null) return style
                    val key = UUID.randomUUID().toString().replace("-", "")
                    photos[key] = decodeWallpaper(bytes)
                    return style.copy(picture = key)
                }
                try {
                    val layout = snapshot.home?.takeIf { BackupSection.HOME in selected }?.let { source ->
                        source.copy(style = source.style.copy(
                            regular = imported(source.style.regular, snapshot.wallpaper),
                            incognito = imported(source.style.incognito, snapshot.privateWallpaper)))
                    }
                    return bookmarks.access { db ->
                        if (BackupSection.HOME in selected && home.read() != originalHome ||
                            BackupSection.TOOLBARS in selected && ToolbarKind.entries.map(bars::read) != originalBars ||
                            BackupSection.SEARCH in selected && catalog.read() != originalSearch ||
                            BackupSection.OPTIONS in selected && readOptions() != originalOptions)
                            throw ProfileChangedException()
                        LibraryMerge(db).apply(history.path, snapshot, selected, recovery, photos.keys) {
                            if (BackupSection.HOME in selected) {
                                requireNotNull(layout)
                                home.write(layout, photos, snapshot.shortcuts)
                                check(home.read() == layout)
                            }
                            if (BackupSection.TOOLBARS in selected) {
                                val shared = sharedToolbar(requireNotNull(snapshot.bars))
                                bars.write(shared)
                                check(bars.read(shared.kind) == shared)
                            }
                            if (BackupSection.SEARCH in selected) saveSearch(snapshot)
                            if (BackupSection.OPTIONS in selected) recovery.commitOptions(requireNotNull(snapshot.options))
                        }
                    }.also {
                        if (BackupSection.BOOKMARKS in selected) bookmarks.onEdit?.run()
                        if (BackupSection.HISTORY in selected) history.onImport?.run()
                    }
                } finally { photos.values.forEach { it.recycle() } }
            }
        }
    }

    private fun saveSearch(snapshot: ProfilePayload) {
        val search = requireNotNull(snapshot.search)
        for (engine in search.engines.filterNot { it.builtIn }) {
            icons.replace(engine, snapshot.icons[engine.id])
        }
        catalog.write(search)
        check(catalog.read() == search)
    }

    companion object {
        fun pending(root: File) = RestorePoint.pending(root)

        suspend fun recover(context: Context, root: File, preferences: SharedPreferences,
                            catalogRoot: File = context.noBackupFilesDir) {
            if (!pending(root)) return
            val point = RestorePoint(root, catalogRoot, preferences)
            LocalBookmarks(context, root).use { store ->
                store.access { LibraryMerge(it).recover(point) }
            }
        }
    }
}
