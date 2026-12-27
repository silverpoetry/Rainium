package silverpoetry.rainium.documents

import java.io.ByteArrayOutputStream
import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class DocumentPolicyTest {
    @Test fun neverNavigateScriptsOrSniffExecutablesAsPages() {
        assertEquals(DocumentKind.TEXT, DocumentPolicy.kind("archive.html", "text/html; charset=UTF-8"))
        assertEquals(DocumentKind.TEXT, DocumentPolicy.kind("x.svg", "image/svg+xml"))
        assertNull(DocumentPolicy.kind("app.pdf", "application/vnd.android.package-archive"))
        assertNull(DocumentPolicy.kind("installer.apk", null))
        assertEquals(DocumentKind.PDF, DocumentPolicy.kind("A.PDF", "application/octet-stream"))
    }

    @Test fun sizesNeverOverflowOrExceedPixelCap() {
        for (size in listOf(PageSize(1,100000), PageSize(100000,100000), PageSize(595,842), PageSize(80000,1))) {
            assertEquals(size, PageSize.unpack(size.packed))
            val image = size.fit(Int.MAX_VALUE, 5f)
            assertTrue(image.pixels in 1..PageSize.MAX_PIXELS.toLong())
            assertTrue(maxOf(image.height, image.width) <= 4096)
        }
    }

    @Test fun cappedTextSupportsChineseAndLongLinesWithoutSplittingSurrogates() {
        val line = "行".repeat(4095) + "📄".repeat(20000)
        val pieces = DocumentPolicy.text(line.byteInputStream()) {}
        assertEquals(line, pieces.joinToString(""))
        assertTrue(pieces.all { it.length <= 4096 && !it.last().isHighSurrogate() })
        val legacy = "中文内容".toByteArray(charset("GB18030"))
        assertEquals("中文内容", DocumentPolicy.text(legacy.inputStream()) {}.single())
    }

    @Test fun rejectOversizeEvenWhenProviderReportsUnknownLength() {
        val out = ByteArrayOutputStream()
        assertThrows(IOException::class.java) {
            DocumentPolicy.copy(ByteArray(4096).inputStream(), out, 4095) {}
        }
        assertEquals(0, out.size())
    }
}
