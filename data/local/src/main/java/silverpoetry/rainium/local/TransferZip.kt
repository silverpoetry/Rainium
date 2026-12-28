package silverpoetry.rainium.local

import java.io.*
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** A bounded, versioned data container. Entry names are identifiers, never
 * extraction paths. CRC is checked for truncation, not for authenticity. */
internal object TransferZip {
    private const val MB = 1024 * 1024
    private const val MAX_ENTRIES = 136 + silverpoetry.rainium.browser.HomeLayout.MAX_SITES
    private val shortcut = Regex("shortcut-[a-f0-9]{64}[.]png")
    private const val MAX_CONTAINER = 28 * MB
    private const val MAX_EXPANDED = 26 * MB
    private const val HEADER = "profile.txt"
    private val marker = "silverpoetry.rainium/profile/1\n".toByteArray()
    private val icon = Regex("icon-[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}[.]png")

    private fun limit(name: String): Int = when (name) {
        HEADER -> 128
        "bookmarks.jsonl", "history.jsonl" -> 10 * MB
        "options.json", "toolbar-phone.json", "toolbar-tablet.json" -> 8192
        "home.json" -> 512 * 1024
        "wallpaper.jpg", "wallpaper-private.jpg" -> 9 * MB
        "search.json" -> 2 * MB
        else -> when {
            icon.matches(name) -> 128 * 1024
            shortcut.matches(name) -> silverpoetry.rainium.platform.ShortcutPicture.MAX_BYTES
            else -> throw IOException("Unknown profile section")
        }
    }

    private fun validate(sizes: Map<String, Long>) {
        if (sizes.size !in 2..MAX_ENTRIES || HEADER !in sizes || sizes.values.sum() !in 1..MAX_EXPANDED.toLong())
            throw IOException("Invalid archive size or missing profile")
        for ((key, size) in sizes) {
            if (size !in 1..limit(key).toLong()) throw IOException("Invalid section size")
        }
        if (("toolbar-phone.json" in sizes) != ("toolbar-tablet.json" in sizes) ||
            (("wallpaper.jpg" in sizes || "wallpaper-private.jpg" in sizes || sizes.keys.any(shortcut::matches)) && "home.json" !in sizes) ||
            (sizes.keys.any { it.startsWith("icon-") } && "search.json" !in sizes))
            throw IOException("Incomplete archive")
    }

    fun write(output: OutputStream, sections: Map<String, ByteArray>) {
        if (HEADER in sections) throw IOException("Reserved section")
        val data = linkedMapOf(HEADER to marker).apply { putAll(sections) }
        validate(data.mapValues { it.value.size.toLong() })
        ZipOutputStream(output.buffered()).use { zip ->
            zip.setLevel(3)
            for ((name, bytes) in data) {
                val entry = ZipEntry(name)
                zip.putNextEntry(entry)
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }

    fun read(input: InputStream, cache: File): Map<String, ByteArray> {
        if (!cache.isDirectory && !cache.mkdirs()) throw IOException("Cannot stage document")
        val staging = File.createTempFile("browser-import-", ".part", cache)
        try {
            staging.outputStream().use { output ->
                val buffer = ByteArray(32 * 1024)
                var total = 0L
                while (true) {
                    val size = input.read(buffer)
                    if (size < 0) break
                    total += size
                    if (size == 0 || total > MAX_CONTAINER) throw IOException("Backup too large or unreadable")
                    output.write(buffer, 0, size)
                }
            }
            return ZipFile(staging).use { zip ->
                if (zip.size() !in 2..MAX_ENTRIES) throw IOException("Unexpected entry count")
                val entries = zip.entries().asSequence().toList()
                val sizes = entries.associate { it.name to it.size }
                if (sizes.size != entries.size) throw IOException("Duplicate profile section")
                validate(sizes)
                fun bytes(entry: ZipEntry): ByteArray = DataInputStream(zip.getInputStream(entry).buffered()).use { stream ->
                    val result = ByteArray(entry.size.toInt())
                    stream.readFully(result)
                    if (stream.read() != -1 || CRC32().apply { update(result) }.value != entry.crc)
                        throw IOException("Damaged profile entry")
                    result
                }
                if (!bytes(entries.single { it.name == HEADER }).contentEquals(marker))
                    throw IOException("Unknown profile version")
                entries.filterNot { it.name == HEADER }.associate { it.name to bytes(it) }
            }
        } finally {
            staging.delete()
        }
    }
}
