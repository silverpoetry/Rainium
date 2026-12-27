package silverpoetry.rainium.scanner

import org.junit.Assert.*
import org.junit.Test

class ShareCodeTest {
    @Test fun roundTripsIntoTheActualGalleryDecoder() {
        for (text in listOf("https://例子.测试/中文?q=1#片段", "http://192.168.42.7:8888/a%2Fb?x=3&y=abc",
                "https://example.org/" + "xyab".repeat(75))) {
            val pixels = checkNotNull(ShareCode.pixels(text, 640))
            assertEquals(-1, pixels.first())
            assertEquals(text, QrDecoder().pixels(640, 640, pixels)?.text)
        }
    }

    @Test fun doesNotTruncateOrAllocateUnlimitedImages() {
        assertNull(ShareCode.pixels("https://site.test/" + "汉".repeat(1800), 768))
        assertNull(ShareCode.pixels("x", Int.MAX_VALUE))
        assertNull(ShareCode.pixels("", 512))
    }
}
