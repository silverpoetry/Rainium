package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import silverpoetry.rainium.browser.LocalExtensionPackage.Slot
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LocalExtensionPackageTest {
    @get:Rule val temp = TemporaryFolder()
    private val target = "https://fixture.invalid/extensions/check.html"
    private val run = UUID.randomUUID()

    private fun archive(name: String = "check.js", size: Int = 1) = ByteArrayOutputStream().apply {
        ZipOutputStream(this).use { zip ->
            for (file in listOf("check.html", "content.js", "manifest.json", name)) {
                zip.putNextEntry(ZipEntry(file))
                zip.write(if (file == name) ByteArray(size) else "@TARGET@ @RUN@".toByteArray())
                zip.closeEntry()
            }
        }
    }.toByteArray().inputStream()

    @Test fun abandonedUpdateLeavesPublishedFilesIntact() {
        val storage = LocalExtensionPackage(temp.root)
        val active = storage.stage(Slot.A, archive(), target, run)
        val inactive = Slot.A.other()
        assertNotEquals(active, storage.stage(inactive, archive(), target, UUID.randomUUID()))
        File(storage.directory(inactive), "check.js").writeText("")
        val restarted = LocalExtensionPackage(temp.root)
        assertThrows(IllegalStateException::class.java) { restarted.fingerprint(inactive) }
        assertEquals(active, restarted.fingerprint(Slot.A))
        assertEquals(active, restarted.stage(inactive, archive(), target, run))
    }

    @Test fun malformedPackageCannotWriteToDisk() {
        val storage = LocalExtensionPackage(temp.root)
        for (input in listOf(archive("../escape"), archive(size = 65537), archive(size = 0),
                             archive("unexpected"), byteArrayOf(0).inputStream())) {
            assertThrows(IllegalArgumentException::class.java) { storage.stage(Slot.A, input, target, run) }
        }
        assertTrue(temp.root.list()!!.isEmpty())
    }

    @Test fun restrictsContentScriptToFixture() {
        val storage = LocalExtensionPackage(temp.root)
        for (url in listOf("https://example.org/", target + "*", target.replace("fixture", "other"), target.replace("https:", "http:"))) {
            assertThrows(IllegalArgumentException::class.java) { storage.stage(Slot.A, archive(), url, run) }
        }
        assertTrue(temp.root.list()!!.isEmpty())
    }
}
