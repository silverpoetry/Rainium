package silverpoetry.rainium.local

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.AtomicFile
import android.util.LruCache
import silverpoetry.rainium.browser.HomeSite
import silverpoetry.rainium.browser.IconOrigin
import silverpoetry.rainium.platform.SiteIcons
import java.io.File
import java.io.IOException
import java.util.function.Consumer
import java.util.concurrent.Executors

/** Main-thread subscriptions, ordered background IO. No URL or hostname in files or filenames. */
class FileSiteIcons(
    directory: File,
    homeDirectory: File,
    private val localIcon: (String, Consumer<Bitmap?>) -> Unit,
) : SiteIcons {
    private val files = SiteIconFiles(directory, homeDirectory, ::read, ::write)
    private var home: Map<IconOrigin, String>? = null
    private val cache = LruCache<IconOrigin, Bitmap>(48)
    // Bound negative entries separately so missing icons never evict real images.
    private val missing = LruCache<IconOrigin, Boolean>(128)
    private val listeners = mutableMapOf<IconOrigin, MutableSet<(Bitmap?) -> Unit>>()
    private val pending = mutableMapOf<IconOrigin, Any>()
    private val main = Handler(Looper.getMainLooper())

    override fun cached(origin: IconOrigin): Bitmap? = cache.get(origin)

    override fun observe(origin: IconOrigin, update: (Bitmap?) -> Unit): AutoCloseable {
        val group = listeners.getOrPut(origin) { mutableSetOf() }
        group.add(update)
        val current = cache.get(origin)
        if (current != null || missing.get(origin) == true) update(current)
        else if (origin !in pending) load(origin, home?.get(origin))
        return AutoCloseable {
            group.remove(update)
            if (group.isEmpty() && listeners[origin] === group) listeners.remove(origin)
        }
    }

    override fun homeSites(sites: List<HomeSite>) {
        val next = automaticSites(sites)
        val previous = home
        if (previous == next) return
        home = next
        io.execute { files.retain(next.keys) }
        previous?.keys?.forEach { origin ->
            if (origin !in next) {
                pending.remove(origin)
                missing.remove(origin)
            }
        }
        next.forEach { (origin, url) ->
            if (previous?.get(origin) == url) return@forEach
            val image = cache.get(origin)
            if (image != null) io.execute { files.save(origin, image, pinned = true) }
            else {
                missing.remove(origin)
                load(origin, url)
            }
        }
    }

    private fun load(origin: IconOrigin, homeUrl: String?) {
        val token = Any()
        pending[origin] = token
        io.execute {
            val bitmap = files.load(origin, pinned = homeUrl != null)
            main.post {
                if (pending[origin] !== token) return@post
                if (bitmap == null && homeUrl != null) {
                    // A late local lookup cannot replace a live favicon or resurrect a removed shortcut.
                    localIcon(homeUrl) { recovered ->
                        if (pending[origin] !== token) return@localIcon
                        if (recovered != null) record(origin, recovered)
                        if (pending[origin] === token) complete(origin, null)
                    }
                } else complete(origin, bitmap)
            }
        }
    }

    private fun complete(origin: IconOrigin, image: Bitmap?) {
        pending.remove(origin)
        if (image != null) cache.put(origin, image) else missing.put(origin, true)
        notify(origin, image)
    }

    override fun record(origin: IconOrigin, icon: Bitmap) {
        if (icon.isRecycled || icon.width !in 1..1024 || icon.height !in 1..1024) return
        val scale = minOf(1f, 96f / maxOf(icon.width, icon.height))
        val small = if (scale == 1f) icon else Bitmap.createScaledBitmap(icon,
            (icon.width * scale).toInt().coerceAtLeast(1), (icon.height * scale).toInt().coerceAtLeast(1), true)
        val image = small.copy(Bitmap.Config.ARGB_8888, false) ?: return
        pending.remove(origin)
        missing.remove(origin)
        if (cache.get(origin)?.sameAs(image) == true) return
        val pinned = home?.containsKey(origin) == true
        io.execute { files.save(origin, image, pinned) }
        complete(origin, image)
    }

    override fun clear() {
        val keep = home?.keys.orEmpty()
        pending.keys.retainAll(keep)
        missing.evictAll()
        cache.snapshot().keys.filterNot { it in keep }.forEach { cache.remove(it) }
        io.execute { files.clear() }
        listeners.keys.filterNot { it in keep }.forEach { notify(it, null) }
    }

    private fun notify(origin: IconOrigin, bitmap: Bitmap?) {
        listeners[origin]?.toList()?.forEach { it(bitmap) }
    }

    private fun write(file: File, image: Bitmap) {
        try {
            val target = AtomicFile(file)
            val stream = target.startWrite()
            try {
                if (!image.compress(Bitmap.CompressFormat.PNG, 100, stream)) throw IOException()
                target.finishWrite(stream)
            } catch (_: IOException) {
                target.failWrite(stream)
            }
        } catch (_: IOException) {
            // Storage pressure must not fail navigation. Keep the memory copy.
        }
    }

    private fun read(file: File): Bitmap? {
        if (file.length() !in 1..65536L) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth !in 1..96 || bounds.outHeight !in 1..96) return null
        return BitmapFactory.decodeFile(file.path)
    }

    private companion object { val io = Executors.newSingleThreadExecutor() }
}
