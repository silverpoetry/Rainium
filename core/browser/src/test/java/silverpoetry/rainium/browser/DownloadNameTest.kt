package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class DownloadNameTest {
    @Test fun renameKeepsTheReviewedTypeAndParent() {
        assertTrue(DownloadName.valid("app.apk", "应用 (1).APK"))
        assertTrue(DownloadName.valid("note", "笔记"))
        assertTrue(DownloadName.valid("a.zip", "简".repeat(83) + ".zip"))
        for (bad in listOf("", " ", ".", "..", ".apk", "../app.apk", "a\\b.apk",
            "x.apk.", "x.apk ", "x.txt", "x", "x\u0000.apk", "x\u202e.apk", "简".repeat(84) + ".apk")) {
            assertFalse(bad, DownloadName.valid("app.apk", bad))
        }
        assertFalse(DownloadName.valid("image.png", "image.apk"))
        assertFalse(DownloadName.valid("image", "image.apk"))
    }
}
