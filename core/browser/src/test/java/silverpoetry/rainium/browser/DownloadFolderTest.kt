package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class DownloadFolderTest {
    @Test fun staysInsideDownloadsWithNoPathGuessing() {
        assertEquals("Download/", DownloadFolder.parse("")?.relative)
        assertEquals("Download/我的文件/压缩包/", DownloadFolder.parse("我的文件/压缩包")?.relative)
        for (invalid in listOf("..", "../files", "/data", "temp/../x", "hidden//a", "foo/", "a\\b", ".a",
            "x/.", "dir/ test", "x ", "a:b", "a\u202eb", "a\nb", "a/b/c/d/e", "中".repeat(43)))
            assertNull(invalid, DownloadFolder.parse(invalid))
    }
}
