package silverpoetry.rainium.local

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.zip.CRC32
import silverpoetry.rainium.search.CatalogStore
import silverpoetry.rainium.search.Engine
import silverpoetry.rainium.search.SearchCatalog

/** Single writer in the UI process. Call on an IO dispatcher. */
class FileCatalog(private val root: File, private val initial: SearchCatalog = SearchCatalog()) : CatalogStore {
    private val current = File(root, "search.bin")
    private val previous = File(root, "search.bak")

    override fun read(): SearchCatalog {
        if (!current.exists() && !previous.exists()) return initial
        return valid(current) ?: valid(previous)?.copy(onlineSuggestions = false) ?: throw IOException("Unreadable search settings")
    }

    override fun write(catalog: SearchCatalog) {
        if (!root.isDirectory && !root.mkdirs()) throw IOException("Cannot create settings directory")
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { output ->
            output.writeInt(2)
            output.writeUTF(catalog.global)
            output.writeUTF(catalog.home.orEmpty())
            output.writeBoolean(catalog.onlineSuggestions)
            output.writeInt(catalog.engines.size)
            catalog.engines.forEach {
                output.writeUTF(it.id)
                output.writeUTF(it.name)
                output.writeUTF(it.template)
            }
            output.writeLong(checksum(bytes.toByteArray()))
        }
        if (current.isFile && current.length() >= 4 &&
            DataInputStream(current.inputStream()).use { it.readInt() } > 2)
            throw IOException("Search settings require a newer browser")
        if (valid(current) != null) replace(previous, current.readBytes())
        else if ((current.exists() || previous.exists()) && valid(previous) == null)
            throw IOException("Existing search settings require recovery")
        replace(current, bytes.toByteArray())
    }

    private fun replace(destination: File, bytes: ByteArray) {
        val temp = File.createTempFile("search", ".tmp", root)
        try {
            FileOutputStream(temp).use {
                it.write(bytes)
                it.fd.sync()
            }
            Files.move(temp.toPath(), destination.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temp.toPath())
        }
    }

    private fun valid(file: File): SearchCatalog? {
        if (!file.isFile || file.length() !in 16..2_000_000L) return null
        return try {
            val bytes = file.readBytes()
            DataInputStream(bytes.inputStream()).use { input ->
                val version = input.readInt()
                if (version !in 1..2) return null
                val global = input.readUTF()
                val home = input.readUTF().ifEmpty { null }
                // Version 1 advertised an inert preference, not consent to transmit input.
                val suggestions = input.readBoolean() && version >= 2
                val count = input.readInt()
                if (count !in 3..128) return null
                val engines = List(count) { Engine(input.readUTF(), input.readUTF(), input.readUTF()) }
                if (input.readLong() != checksum(bytes, bytes.size - 8) || input.read() != -1) return null
                SearchCatalog(engines, global, home, suggestions)
            }
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun checksum(bytes: ByteArray, length: Int = bytes.size) =
        CRC32().apply { update(bytes, 0, length) }.value
}
