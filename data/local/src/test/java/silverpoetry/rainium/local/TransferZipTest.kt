package silverpoetry.rainium.local

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TransferZipTest {
    @get:Rule val folder = TemporaryFolder()

    private fun zip(vararg keys: String, data: ByteArray = "{}".toByteArray()) =
        ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { out ->
                for (key in keys) {
                    out.putNextEntry(ZipEntry(key))
                    out.write(if (key == "profile.txt") "silverpoetry.rainium/profile/1\n".toByteArray() else data)
                    out.closeEntry()
                }
            }
        }.toByteArray()

    private fun reject(bytes: ByteArray) {
        assertTrue(runCatching { TransferZip.read(bytes.inputStream(), folder.root) }.isFailure)
        assertTrue(folder.root.listFiles()!!.isEmpty())
    }

    @Test fun noForeignFilesTraversalPartialPairsOrBombs() {
        for (name in listOf("../bookmarks.db", "secret.json", "/home.json", "cookies", "downloads",
            "toolbar-tablet.json", "wallpaper.jpg", "wallpaper-private.jpg", "icon-11111111-2222-3333-4444-555555555555.png")) {
            reject(zip("profile.txt", name))
        }
        reject(zip("profile.txt", "options.json", data = ByteArray(2_000_000)))
        reject(zip("bookmarks.jsonl"))
        reject(zip("profile.txt"))
        reject(zip("profile.txt", "home.json").dropLast(10).toByteArray())
    }

    @Test fun twoWallpapersKeepSeparateNamesAndBytes() {
        val sections = mapOf("home.json" to "{}".toByteArray(),
            "wallpaper.jpg" to byteArrayOf(5, 6), "wallpaper-private.jpg" to byteArrayOf(7, 8))
        val buffer = ByteArrayOutputStream()
        TransferZip.write(buffer, sections)
        val data = TransferZip.read(buffer.toByteArray().inputStream(), folder.root)
        assertEquals(sections.keys, data.keys)
        sections.forEach { (entry, bytes) -> assertArrayEquals(bytes, data.getValue(entry)) }
        assertTrue(folder.root.listFiles()!!.isEmpty())
    }

    @Test fun roundTripLeavesNoStagingFile() {
        val file = ByteArrayOutputStream()
        val data = mapOf("options.json" to "{}".toByteArray(), "home.json" to "{}".toByteArray())
        TransferZip.write(file, data)
        val read = TransferZip.read(file.toByteArray().inputStream(), folder.root)
        assertEquals(data.keys, read.keys)
        data.forEach { (name, value) -> assertArrayEquals(value, read.getValue(name)) }
        assertTrue(folder.root.listFiles()!!.isEmpty())
    }
}
