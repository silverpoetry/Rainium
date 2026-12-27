package silverpoetry.rainium.local

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.AtomicFile
import android.util.LruCache
import silverpoetry.rainium.browser.IconOrigin
import silverpoetry.rainium.platform.SiteIcons
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.Executors

/** Main-thread subscriptions, ordered background IO. No URL or hostname in files or filenames. */
class FileSiteIcons(private val directory: File) : SiteIcons {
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
        else if (origin !in pending) {
            val token = Any()
            pending[origin] = token
            io.execute {
                val bitmap = read(file(origin))
                main.post {
                    if (pending[origin] !== token) return@post
                    pending.remove(origin)
                    if (bitmap != null) cache.put(origin, bitmap) else missing.put(origin, true)
                    notify(origin, bitmap)
                }
            }
        }
        return AutoCloseable {
            group.remove(update)
            if (group.isEmpty() && listeners[origin] === group) listeners.remove(origin)
        }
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
        cache.put(origin, image)
        notify(origin, image)
        io.execute {
            try {
                val target = AtomicFile(file(origin))
                val stream = target.startWrite()
                try {
                    if (!image.compress(Bitmap.CompressFormat.PNG, 100, stream)) throw IOException()
                    target.finishWrite(stream)
                } catch (_: IOException) {
                    target.failWrite(stream)
                }
                val entries = files()
                if (entries.size > 256) entries.sortedBy { it.lastModified() }.take(entries.size - 256).forEach { it.delete() }
            } catch (_: IOException) {
                // Storage pressure must not fail navigation. Keep the memory copy.
            }
        }
    }

    override fun clear() {
        pending.clear()
        missing.evictAll()
        cache.evictAll()
        io.execute { files().forEach { it.delete() } }
        listeners.keys.toList().forEach { notify(it, null) }
    }

    private fun notify(origin: IconOrigin, bitmap: Bitmap?) {
        listeners[origin]?.toList()?.forEach { it(bitmap) }
    }

    private fun file(origin: IconOrigin): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(origin.value.toByteArray())
        val key = android.util.Base64.encodeToString(digest, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)
        return File(directory, "$key.png")
    }

    private fun files() = directory.listFiles { file -> file.extension == "png" }.orEmpty()

    private fun read(file: File): Bitmap? {
        if (file.length() !in 1..65536L) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth !in 1..96 || bounds.outHeight !in 1..96) return null
        return BitmapFactory.decodeFile(file.path)
    }

    private companion object { val io = Executors.newSingleThreadExecutor() }
}
