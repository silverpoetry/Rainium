package silverpoetry.rainium.player

import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class HlsPlaylistTest {
    private val vod = "#EXTM3U\n#EXT-X-TARGETDURATION:5\n#EXTINF:5,\npart.ts\n#EXT-X-ENDLIST"
    private fun read(text: String, limit: Int = 8192) = HlsPlaylist.read(text.byteInputStream(), limit)

    @Test fun preservesVodAndVariantLists() {
        for (text in listOf(vod, "\uFEFF" + vod.replace("\n", "\r\n"),
            "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=200000\nvideo/index.m3u8")) {
            assertArrayEquals(text.toByteArray(), read(text))
        }
    }

    @Test fun rejectsUnboundedOrProtectedMedia() {
        for (text in listOf("", "not a playlist", vod.substringBefore("#EXT-X-ENDLIST"),
            vod + "\n#EXT-X-KEY:METHOD=AES-128,URI=\"key\"",
            vod + "\n#EXT-X-SESSION-KEY:METHOD=SAMPLE-AES",
            vod + "\n#EXT-X-CONTENT-STEERING:SERVER-URI=\"x\"",
            vod + "\n#EXT-X-PART:DURATION=0.1")) {
            assertThrows(IOException::class.java) { read(text) }
        }
        assertThrows(IOException::class.java) { read(vod, 20) }
    }
}
