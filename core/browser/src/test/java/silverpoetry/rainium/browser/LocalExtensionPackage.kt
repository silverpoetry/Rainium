package silverpoetry.rainium.browser

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import java.util.zip.ZipInputStream

/** Installs only the bundled, four-file diagnostic template. No third-party archive input. */
class LocalExtensionPackage(parent: File) {
    private val base = parent.canonicalFile

    enum class Slot {
        A, B;

        fun other() = if (this == A) B else A
    }

    fun directory(slot: Slot) = File(base, "mv3-" + slot.name)

    fun stage(slot: Slot, archive: InputStream, target: String, run: UUID): String {
        require(TARGET.matches(target)) { "Unexpected test origin" }
        val files = readArchive(archive)
        val manifest = files.getValue("manifest.json").decodeToString(throwOnInvalidSequence = true)
        check(manifest.contains("@TARGET@") && manifest.contains("@RUN@"))
        files["manifest.json"] = manifest.replace("@TARGET@", target).replace("@RUN@", run.toString()).toByteArray()
        val root = directory(slot)
        check(root.isDirectory || root.mkdir())
        check(!Files.isSymbolicLink(root.toPath()) && root.canonicalFile == root)
        check(checkNotNull(root.list()).all { it in NAMES })
        for (name in NAMES) {
            val file = File(root, name).toPath()
            check(!Files.isSymbolicLink(file))
            Files.deleteIfExists(file)
            Files.write(file, files.getValue(name), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
        }
        return fingerprint(slot)
    }

    fun fingerprint(slot: Slot): String {
        val root = directory(slot)
        check(root.canonicalFile == root && root.list()?.sorted() == NAMES)
        val digest = MessageDigest.getInstance("SHA-256")
        for (name in NAMES) {
            val path = File(root, name).toPath()
            check(Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) && Files.size(path) in 1..LIMIT)
            digest.update(name.toByteArray())
            digest.update(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path)))
        }
        return Base64.getEncoder().encodeToString(digest.digest())
    }

    private fun readArchive(input: InputStream): MutableMap<String, ByteArray> {
        val files = mutableMapOf<String, ByteArray>()
        ZipInputStream(input).use { zip ->
            val buffer = ByteArray(4096)
            while (true) {
                val entry = zip.nextEntry ?: break
                require(entry.name in NAMES && entry.name !in files && !entry.isDirectory)
                val bytes = ByteArrayOutputStream()
                while (true) {
                    val count = zip.read(buffer)
                    if (count < 0) break
                    require(bytes.size() + count <= LIMIT)
                    bytes.write(buffer, 0, count)
                }
                require(bytes.size() > 0)
                files[entry.name] = bytes.toByteArray()
            }
        }
        require(files.keys == NAMES.toSet())
        return files
    }

    companion object {
        private const val LIMIT = 65536L
        private val NAMES = listOf("check.html", "check.js", "content.js", "manifest.json")
        private val TARGET = Regex("""https://fixture[.]invalid/extensions/check[.]html""")

        fun idFromKey(encoded: String): String {
            val key = Base64.getDecoder().decode(encoded)
            val hash = MessageDigest.getInstance("SHA-256").digest(key)
            return buildString {
                for (i in 0 until 16) {
                    val value = hash[i].toInt() and 255
                    append('a' + (value ushr 4))
                    append('a' + (value and 15))
                }
            }
        }
    }
}
