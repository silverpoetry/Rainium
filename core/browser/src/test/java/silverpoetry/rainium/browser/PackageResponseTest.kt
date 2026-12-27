package silverpoetry.rainium.browser

import org.junit.Test
import org.junit.Assert.*

class PackageResponseTest {
    @Test fun onlyExactSuffixCanAppend() {
        val continuation = requireNotNull(PackageResponse.accept(206, 47, 53, "bytes 47-99/100"))
        assertEquals(47L, continuation.offset)
        assertEquals(100L, continuation.total)
        for (invalid in listOf(null, "bytes 0-99/100", "bytes 47-98/100", "bytes 47-99/*",
            "bytes 46-98/99", "bytes 47-99/101", "bytes 47-99/100\n", "bytes 47-999999998/999999999")) {
            assertNull(PackageResponse.accept(206, 47, -1, invalid))
        }
        assertNull(PackageResponse.accept(206, 47, 100, "bytes 47-99/100"))
        assertNull(PackageResponse.accept(206, 0, 100, "bytes 0-99/100"))
        assertNull(PackageResponse.accept(416, 100, 0, "bytes */100"))
    }

    @Test fun completeResponseResetsPartialEvenWhenServerIgnoresRange() {
        assertEquals(0L, PackageResponse.accept(200, 400, 900, null)?.offset)
        assertEquals(-1L, PackageResponse.accept(200, 0, -1, null)?.total)
        assertNull(PackageResponse.accept(200, 300, 100, "bytes 300-399/400"))
        assertNull(PackageResponse.accept(200, 0, Crx3Package.MAX_FILE + 1L, null))
        assertNull(PackageResponse.accept(200, 100, 0, null))
    }

    @Test fun signedTextCannotChoosePathOrDoubleExtension() {
        assertEquals("沉浸式翻译 - 1.36.5.crx", packageFilename("沉浸式翻译", "1.36.5"))
        assertEquals("Edge.crx", packageFilename("../../../", "evil.apk"))
        assertEquals("a x apk.crx", packageFilename("../a\\x.\u202eapk", "1/3"))
        assertTrue(packageFilename("长".repeat(512), "9.0.0").toByteArray().size < 200)
    }
}
