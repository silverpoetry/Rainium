package silverpoetry.rainium.local

import android.util.AtomicFile
import android.graphics.Bitmap
import silverpoetry.rainium.platform.HomeImages
import silverpoetry.rainium.platform.ShortcutPicture
import silverpoetry.rainium.platform.decodeWallpaper
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONException
import org.json.JSONObject
import silverpoetry.rainium.browser.*
import java.io.File
import java.io.IOException

/** Versioned, app-private preferences. Never resolve a shortcut while reading its label. */
class FileHome(private val root: File) : HomeImages {
    private val file = AtomicFile(File(root, "home-layout.json"))

    override fun read(): HomeLayout = synchronized(lock) {
        try {
            val json = file.openRead().use {
                require(it.channel.size() in 1..524288L)
                JSONObject(it.readBytes().toString(Charsets.UTF_8))
            }
            LayoutCodec.home(json)
        } catch (missing: java.io.FileNotFoundException) {
            if (file.baseFile.exists()) throw missing
            HomeLayout()
        } catch (invalid: JSONException) {
            throw IOException("Unreadable home settings", invalid)
        } catch (invalid: IllegalArgumentException) {
            throw IOException("Invalid home settings", invalid)
        }
    }

    private val photos = File(root, "wallpapers")

    /** One bounded display image per window. A late decode cannot refill an evicted cache. */
    private data class Preview(val key: String, val size: WallpaperSize, val bitmap: Bitmap)
    private class Slot(val entry: Preview? = null)
    private val cache = AtomicReference(Slot())

    override fun preview(style: WallpaperStyle, target: WallpaperSize): Bitmap? =
        cache.get().entry?.takeIf { it.key == style.picture && it.size == target && !it.bitmap.isRecycled }?.bitmap

    override fun releasePreview() { cache.set(Slot()) }

    override fun picture(style: WallpaperStyle, target: WallpaperSize?, cacheForDisplay: Boolean): Bitmap? = synchronized(lock) {
        val key = style.picture ?: return null
        val path = File(photos, "$key.jpg")
        if (path.length() !in 1..16_777_216L) return null
        val before = cache.get()
        if (target != null) preview(style, target)?.let { return it }
        val bitmap = try {
            decodeWallpaper(path, target)
        } catch (_: IOException) {
            return null
        } catch (_: IllegalArgumentException) {
            return null
        } catch (_: SecurityException) {
            return null
        }
        if (cacheForDisplay && target != null) cache.compareAndSet(before, Slot(Preview(key, target, bitmap)))
        bitmap
    }

    private val artwork = ShortcutFiles(root)

    override fun shortcut(icon: ShortcutIcon.Picture): ShortcutPicture? = synchronized(lock) { artwork.read(icon) }
    override fun pin(site: HomeSite): PinResult = pin(site, null)
    override fun pin(site: HomeSite, image: ShortcutPicture?): PinResult = synchronized(lock) {
        val current = read()
        val updated = current.pin(site)
        when {
            updated == null -> PinResult(current, PinResult.Status.FULL)
            updated == current -> PinResult(current, PinResult.Status.EXISTING)
            else -> {
                val pictures = if (image == null) emptyMap() else mapOf(image.icon.key to image)
                write(updated, emptyMap(), pictures)
                PinResult(updated, PinResult.Status.ADDED)
            }
        }
    }

    internal fun reset(group: ResetGroup) = synchronized(lock) {
        val restored = read().resetHomeGroup(group)
        write(restored)
        check(read() == restored)
    }

    override fun write(layout: HomeLayout) = write(layout, emptyMap(), emptyMap())

    override fun write(layout: HomeLayout, wallpapers: Map<String, Bitmap>, shortcuts: Map<String, ShortcutPicture>): Unit =
        synchronized(lock) {
            val previous = read() // Refuse to overwrite a newer or damaged file.
            artwork.publish(layout, previous, shortcuts) { persist(layout, wallpapers) }
        }

    private fun persist(layout: HomeLayout, replacements: Map<String, Bitmap>) {
        val keep = layout.style.wallpaperKeys
        val json = LayoutCodec.home(layout)
        val created = mutableListOf<File>()
        try {
            for ((key, bitmap) in replacements) {
                if (key !in keep || bitmap.isRecycled || bitmap.width > 3072 ||
                    bitmap.height > 3072 || bitmap.width.toLong() * bitmap.height > 5_000_000L) {
                    throw IOException("Invalid wallpaper replacement")
                }
                val image = File(photos, "$key.jpg")
                if (image.exists()) throw IOException("Wallpaper key already exists")
                val target = AtomicFile(image)
                val stream = target.startWrite()
                created.add(image)
                try {
                    if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 92, stream)) throw IOException()
                    stream.fd.sync()
                    target.finishWrite(stream)
                } catch (error: Exception) {
                    target.failWrite(stream)
                    throw error
                }
            }
            writePreferences(json)
        } catch (error: Exception) {
            created.forEach { it.delete() }
            if (error is IOException) throw error
            throw IOException("Cannot save wallpapers", error)
        }
        if (cache.get().entry?.key !in keep) releasePreview()
        photos.listFiles()?.filter { it.name.matches(IMAGE_KEY) && it.nameWithoutExtension !in keep }
            ?.forEach { it.delete() }
    }

    private fun writePreferences(json: JSONObject) {
        val output = file.startWrite()
        try {
            val bytes = json.toString().toByteArray()
            if (bytes.size > 524288) throw IOException("Home settings are too large")
            output.write(bytes)
            output.fd.sync()
            file.finishWrite(output)
        } catch (error: IOException) {
            file.failWrite(output)
            throw error
        }
    }

    private companion object {
        val lock = Any()
        val IMAGE_KEY = Regex("[a-f0-9]{32}[.]jpg")
    }
}
