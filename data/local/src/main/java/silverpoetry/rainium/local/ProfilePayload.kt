package silverpoetry.rainium.local

import android.graphics.BitmapFactory
import android.util.JsonReader
import android.util.JsonToken
import org.json.JSONArray
import org.json.JSONObject
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.platform.ShortcutPicture
import silverpoetry.rainium.search.Engine
import silverpoetry.rainium.search.SearchCatalog
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.StringReader
import java.net.URI
import java.io.InputStreamReader

/** Old archives store the two possible levels as a boolean. Keep an
 * absent level distinct from 0, especially for partial imports and rollback. */
internal data class SavedOptions(val flags: Map<BrowserOption, Boolean>, val softness: Int?) {
    val size get() = flags.size + if (softness == null) 0 else 1

    companion object {
        fun snapshot(values: Map<String, *>, includeDefaults: Boolean = true): SavedOptions {
            val flags = BrowserOption.snapshot(values, includeDefaults)
            val level = (values[GlassSoftness.KEY] as? Int)?.coerceIn(0, 100)
            return SavedOptions(if (includeDefaults && level != null)
                flags - BrowserOption.STRONG_GLASS_BLUR else flags, level)
        }
    }
}

/** Explicit allowlist of portable data. Nullable means absent, not "reset".
 * Never copy files from the Chromium profile or trust an imported destination path. */
internal data class ProfilePayload @JvmOverloads constructor(
    val bookmarks: List<Bookmark>? = null,
    val history: List<Visit>? = null,
    val home: HomeLayout? = null,
    val wallpaper: ByteArray? = null,
    val bars: List<Toolbar>? = null,
    val search: SearchCatalog? = null,
    val icons: Map<String, ByteArray> = emptyMap(),
    val options: SavedOptions? = null,
    val shortcuts: Map<String, ShortcutPicture> = emptyMap(),
    val privateWallpaper: ByteArray? = null,
) {
    fun describe(): List<BackupPart> = buildList {
        bookmarks?.let { add(BackupPart(BackupSection.BOOKMARKS, it.size)) }
        history?.let { add(BackupPart(BackupSection.HISTORY, it.size)) }
        home?.let { add(BackupPart(BackupSection.HOME, it.sites.size,
            details = buildList {
                if (wallpaper != null) add("含普通壁纸")
                if (privateWallpaper != null) add("含无痕壁纸")
                if (shortcuts.isNotEmpty()) add("自定义图标 " + shortcuts.size)
            })) }
        bars?.let { all ->
            val ids = all.flatMap { it.extensions + it.menuExtensions }.distinct()
            add(BackupPart(BackupSection.TOOLBARS, all.size, details = ids))
        }
        search?.let { catalog ->
            val targets = listOf(catalog.global, catalog.home ?: catalog.global).distinct().map { id ->
                val selected = catalog.engines.first { it.id == id }
                selected.name + " · " + URI(selected.template.replace("%s", "x")).host
            }
            add(BackupPart(BackupSection.SEARCH, catalog.engines.size, details = targets))
        }
        options?.let { add(BackupPart(BackupSection.OPTIONS, it.size)) }
    }

    fun encode(): Map<String, ByteArray> = buildMap {
        bookmarks?.let { list ->
            put("bookmarks.jsonl", lines(list) {
                JSONObject().put("url", it.url).put("title", it.title).put("folder", it.folder)
            })
        }
        history?.let { list ->
            put("history.jsonl", lines(list) {
                JSONObject().put("url", it.url).put("title", it.title).put("time", it.time)
            })
        }
        home?.let { put("home.json", LayoutCodec.home(it).bytes()) }
        if (wallpaper != null) put("wallpaper.jpg", wallpaper)
        if (privateWallpaper != null) put("wallpaper-private.jpg", privateWallpaper)
        require(shortcuts.keys == home?.pictureKeys.orEmpty())
        shortcuts.forEach { (id, icon) -> put("shortcut-$id.png", icon.bytes()) }
        bars?.forEach { put(toolbarName(it.kind), LayoutCodec.toolbar(it).bytes()) }
        search?.let { catalog ->
            val engines = catalog.engines.map {
                JSONObject().put("id", it.id).put("name", it.name).put("template", it.template)
            }
            put("search.json", JSONObject().put("engines", JSONArray(engines))
                .put("global", catalog.global).put("home", catalog.home.orEmpty()).bytes())
            icons.forEach { (id, icon) -> put("icon-$id.png", icon) }
        }
        options?.let { put("options.json", optionBytes(it)) }
    }

    companion object {
        const val BOOKMARK_LIMIT = 25_000
        private fun toolbarName(kind: ToolbarKind) = "toolbar-" + kind.name.lowercase() + ".json"
        private fun JSONObject.bytes() = toString().toByteArray()
        internal fun optionBytes(options: SavedOptions): ByteArray {
            val json = JSONObject()
            options.flags.forEach { (key, enabled) -> json.put(key.key, enabled) }
            options.softness?.let { json.put(GlassSoftness.KEY, it) }
            return json.bytes()
        }

        internal fun readOptions(bytes: ByteArray): SavedOptions {
            val json = json(bytes.decodeToString(throwOnInvalidSequence = true))
            val known = BrowserOption.entries.associateBy { it.key }
            // Retire the redundant layout flag at the archive boundary only.
            json.remove("floating_toolbar")
            val level = if (json.has(GlassSoftness.KEY)) {
                val value = json.remove(GlassSoftness.KEY)
                require(value is Int && value in 0..100)
                value
            } else null
            return SavedOptions(json.keys().asSequence().associate { name ->
                requireNotNull(known[name]) to (json.get(name) as Boolean)
            }, level)
        }

        private fun <T> lines(items: List<T>, encode: (T) -> JSONObject): ByteArray {
            val stream = ByteArrayOutputStream()
            if (items.isEmpty()) stream.write(10)
            items.forEach {
                val line = encode(it).bytes()
                if (line.size > 64*1024 || stream.size() + line.size + 1 > 10*1024*1024)
                    throw IOException("Profile collection too large")
                stream.write(line)
                stream.write(10)
            }
            return stream.toByteArray()
        }

        /** Check nesting, value count and duplicate keys before using Android's permissive DOM parser. */
        private fun json(raw: String): JSONObject {
            JsonReader(StringReader(raw)).use { reader ->
                var values = 0
                fun accept(depth: Int) {
                    require(depth <= 8 && ++values < 8192)
                    when (reader.peek()) {
                        JsonToken.BEGIN_OBJECT -> {
                            reader.beginObject()
                            val names = mutableSetOf<String>()
                            while (reader.hasNext()) {
                                require(names.add(reader.nextName()))
                                accept(depth + 1)
                            }
                            reader.endObject()
                        }
                        JsonToken.BEGIN_ARRAY -> {
                            reader.beginArray()
                            while (reader.hasNext()) accept(depth + 1)
                            reader.endArray()
                        }
                        JsonToken.STRING, JsonToken.NUMBER -> reader.nextString()
                        JsonToken.BOOLEAN -> reader.nextBoolean()
                        else -> throw IOException("Invalid setting")
                    }
                }
                check(reader.peek() == JsonToken.BEGIN_OBJECT)
                accept(1)
                require(reader.peek() == JsonToken.END_DOCUMENT)
            }
            return JSONObject(raw)
        }

        private fun <T> rows(bytes: ByteArray, max: Int, parse: (JSONObject) -> T): List<T> = buildList {
            InputStreamReader(bytes.inputStream(), Charsets.UTF_8.newDecoder()).buffered().useLines { list ->
                list.forEach { line ->
                    if (line.isEmpty() && bytes.size == 1) return@forEach
                    require(line.length in 2..65536 && size < max)
                    add(parse(json(line)))
                }
            }
        }

        private fun ByteArray.image(mime: String, largest: Int): ByteArray {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(this, 0, size, options)
            require(options.outMimeType == mime && options.outHeight in 1..largest && options.outWidth in 1..largest)
            require(options.outWidth.toLong() * options.outHeight <= 5_000_000L)
            return this
        }

        fun decode(entries: Map<String, ByteArray>): ProfilePayload {
            fun entry(name: String) = entries[name]?.let { json(it.decodeToString(throwOnInvalidSequence = true)) }
            fun JSONObject.text(key: String) = get(key) as String
            val bookmarks = entries["bookmarks.jsonl"]?.let { bytes ->
                rows(bytes, BOOKMARK_LIMIT) { Bookmark(it.text("url"), it.text("title"), it.text("folder")) }
                    .also { require(it.distinctBy { item -> item.url }.size == it.size) }
            }
            val now = System.currentTimeMillis()
            val history = entries["history.jsonl"]?.let { bytes ->
                rows(bytes, VisitHistory.MAX_ENTRIES) {
                    val url = it.text("url")
                    val title = it.text("title")
                    val visited = it.getLong("time")
                    require(visited in 0..(now + 86_400_000L) && title.length <= 512 && '#' !in url)
                    requireNotNull(Visit.create(url, BrowsingMode.REGULAR)).copy(title = title, time = visited)
                }.also { require(it.distinctBy { item -> item.url }.size == it.size) }
            }
            val home = entry("home.json")?.let(LayoutCodec::home)
            val pictures = entries.filterKeys { it.startsWith("shortcut-") }
            val keys = home?.pictureKeys.orEmpty()
            require(pictures.keys == keys.mapTo(mutableSetOf()) { "shortcut-$it.png" })
            val shortcuts = keys.associateWith { key ->
                ShortcutPicture.decode(key, pictures.getValue("shortcut-$key.png"))
            }
            val photo = entries["wallpaper.jpg"]?.image("image/jpeg", 3072)
            val night = entries["wallpaper-private.jpg"]?.image("image/jpeg", 3072)
            require((home?.style?.regular?.picture != null) == (photo != null))
            require((home?.style?.incognito?.picture != null) == (night != null))
            val bars = if (entries.containsKey(toolbarName(ToolbarKind.PHONE))) ToolbarKind.entries.map {
                LayoutCodec.toolbar(requireNotNull(entry(toolbarName(it))), it)
            } else null
            val search = entry("search.json")?.let {
                val engines = it.getJSONArray("engines")
                require(engines.length() in 3..128)
                val items = List(engines.length()) { i ->
                    with(engines.getJSONObject(i)) { Engine(text("id"), text("name"), text("template")) }
                }
                // Restoring settings is never consent to sending queries while typing.
                SearchCatalog(items, it.text("global"), it.text("home").ifEmpty { null }, onlineSuggestions = false)
            }
            val icons = entries.filterKeys { it.startsWith("icon-") }.map { (name, image) ->
                val id = name.removePrefix("icon-").removeSuffix(".png")
                require(search?.engines?.any { it.id == id && !it.builtIn } == true)
                id to image.image("image/png", 512)
            }.toMap()
            val options = entries["options.json"]?.let(::readOptions)?.also { require(it.size > 0) }
            return ProfilePayload(bookmarks, history, home, photo, bars, search, icons, options, shortcuts, night)
        }
    }
}
