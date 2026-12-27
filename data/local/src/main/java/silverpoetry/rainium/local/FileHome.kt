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

    override fun preview(style: HomeStyle, target: WallpaperSize): Bitmap? =
        cache.get().entry?.takeIf { it.key == style.picture && it.size == target && !it.bitmap.isRecycled }?.bitmap

    override fun releasePreview() { cache.set(Slot()) }

    override fun picture(style: HomeStyle, target: WallpaperSize?): Bitmap? = synchronized(lock) {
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
        if (target != null) cache.compareAndSet(before, Slot(Preview(key, target, bitmap)))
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
                write(updated, null, pictures)
                PinResult(updated, PinResult.Status.ADDED)
            }
        }
    }

    /** Keep user links, their folders and order. The wallpaper is an independent choice. */
    internal fun reset(wallpaper: Boolean) = synchronized(lock) {
        val existing = read()
        val restored = if (wallpaper) existing.copy(style = HomeStyle())
            else HomeLayout(sites = existing.sites, style = existing.style)
        write(restored)
        check(read() == restored)
    }

    override fun write(layout: HomeLayout) = write(layout, null)

    override fun write(layout: HomeLayout, replacement: Bitmap?) = write(layout, replacement, emptyMap())

    override fun write(layout: HomeLayout, replacement: Bitmap?, shortcuts: Map<String, ShortcutPicture>): Unit =
        synchronized(lock) {
            val previous = read() // Refuse to overwrite a newer or damaged file.
            artwork.publish(layout, previous, shortcuts) { persist(layout, replacement) }
        }

    private fun persist(layout: HomeLayout, replacement: Bitmap?) {
        val style = layout.style
        val json = LayoutCodec.home(layout)
        val image = style.picture?.let { File(photos, "$it.jpg") }
        if (replacement != null) {
            if (image == null || image.exists() || replacement.isRecycled || replacement.width > 3072 ||
                replacement.height > 3072 || replacement.width.toLong() * replacement.height > 5_000_000L) {
                throw IOException("Invalid wallpaper replacement")
            }
            val target = AtomicFile(image)
            val stream = target.startWrite()
            try {
                if (!replacement.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, stream)) throw IOException()
                stream.fd.sync()
                target.finishWrite(stream)
            } catch (error: Exception) {
                target.failWrite(stream)
                if (error is IOException) throw error
                throw IOException("Cannot encode wallpaper", error)
            }
        }
        try {
            writePreferences(json)
        } catch (error: IOException) {
            if (replacement != null) image?.delete()
            throw error
        }
        if (cache.get().entry?.key != style.picture || replacement != null) releasePreview()
        photos.listFiles()?.filter { it != image && it.name.matches(IMAGE_KEY) }?.forEach { it.delete() }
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
