package silverpoetry.rainium.local

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import silverpoetry.rainium.search.*

class FileEngineIcons(root: File) : EngineIcons {
    private val directory = File(root, "engine-icons")

    private fun path(engine: Engine): File {
        require(!engine.builtIn)
        return File(directory, engine.iconKey() + ".png")
    }

    override fun read(engine: Engine): ByteArray? {
        val file = path(engine)
        if (!file.isFile || file.length() !in 1..MAX_SIZE) return null
        return file.readBytes()
    }

    override fun replace(engine: Engine, png: ByteArray?) {
        val target = path(engine)
        if (png == null) {
            Files.deleteIfExists(target.toPath())
            return
        }
        require(png.size in 1..MAX_SIZE)
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot create icon directory")
        val pending = File.createTempFile("icon", ".tmp", directory)
        try {
            FileOutputStream(pending).use {
                it.write(png)
                it.fd.sync()
            }
            Files.move(pending.toPath(), target.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(pending.toPath())
        }
    }

    override fun retain(catalog: SearchCatalog) {
        val keep = catalog.engines.filterNot { it.builtIn }.mapTo(mutableSetOf()) { path(it) }
        directory.listFiles()?.forEach {
            if (it !in keep && it.isFile && it.extension in setOf("png", "tmp")) it.delete()
        }
    }

    private companion object {
        const val MAX_SIZE = 128 * 1024
    }
}
