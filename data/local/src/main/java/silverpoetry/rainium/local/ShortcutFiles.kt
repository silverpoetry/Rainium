package silverpoetry.rainium.local

import android.util.AtomicFile
import android.util.LruCache
import silverpoetry.rainium.browser.HomeLayout
import silverpoetry.rainium.browser.ShortcutIcon
import silverpoetry.rainium.browser.pictureKeys
import silverpoetry.rainium.platform.ShortcutPicture
import java.io.File
import java.io.IOException

/** Immutable icon files. Publish the layout last, collect unreferenced pictures only after commit. */
internal class ShortcutFiles(root: File) {
    private val directory = File(root, "shortcut-icons")
    private val memory = LruCache<String, ShortcutPicture>(HomeLayout.MAX_SITES)

    private fun path(icon: ShortcutIcon.Picture) = File(directory, icon.key + ".png")

    fun read(icon: ShortcutIcon.Picture): ShortcutPicture? {
        memory.get(icon.key)?.let { return it }
        return try {
            val file = path(icon)
            if (file.length() !in 1..ShortcutPicture.MAX_BYTES.toLong()) return null
            ShortcutPicture.decode(icon.key, file.readBytes()).also { memory.put(icon.key, it) }
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    private fun store(icon: ShortcutIcon.Picture, png: ByteArray) {
        val target = AtomicFile(path(icon))
        val stream = target.startWrite()
        try {
            stream.write(png)
            stream.fd.sync()
            target.finishWrite(stream)
        } catch (e: IOException) {
            target.failWrite(stream)
            throw e
        }
        if (!target.readFully().contentEquals(png)) throw IOException("Uncommitted shortcut picture")
    }

    fun publish(layout: HomeLayout, previous: HomeLayout, images: Map<String, ShortcutPicture>, writeLayout: () -> Unit) {
        val keys = layout.pictureKeys
        val existing = previous.pictureKeys
        val newlyCreated = mutableListOf<File>()
        try {
            for (key in keys) {
                val icon = ShortcutIcon.Picture(key)
                val image = images[key]
                if (image != null) {
                    if (image.icon != icon) throw IOException("Wrong shortcut picture")
                    val png = image.bytes()
                    val file = path(icon)
                    if (file.length() == png.size.toLong() && file.readBytes().contentEquals(png)) continue
                    if (!file.exists()) newlyCreated.add(file)
                    store(icon, png)
                } else if (key !in existing) {
                    // Missing old art must not prevent a rename. Reject new dangling references.
                    throw IOException("Missing shortcut picture")
                }
            }
            writeLayout()
        } catch (failure: Exception) {
            newlyCreated.forEach { it.delete() }
            throw failure
        }
        for (key in existing - keys) {
            memory.remove(key)
            path(ShortcutIcon.Picture(key)).delete()
        }
        for ((key, image) in images) if (key in keys) memory.put(key, image)
    }
}
