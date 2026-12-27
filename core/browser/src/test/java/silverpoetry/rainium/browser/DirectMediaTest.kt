package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class DirectMediaTest {
    private val page = "https://watch.example/one"
    private fun direct(uri: String) = DirectMedia.from(page, uri, NavigationPolicy.HTTPS)

    @Test fun exactResourceAndOrigin() {
        val url = "https://watch.example:443/a/video.MP4?sig=example"
        val source = checkNotNull(direct(url))
        assertEquals(url, source.uri.toString())
        assertFalse(source.toString().contains("sig="))
        assertNotNull(direct("https://watch.example/sample.webm"))
    }

    @Test fun playlistsBindAllResourcesToOriginalServer() {
        val root = checkNotNull(direct("https://watch.example/a.M3U8?sig=one"))
        assertTrue(root.hls)
        assertTrue(root.permitsChild(root.uri.resolve("v/part.ts?sig=two")))
        assertFalse(checkNotNull(direct("https://watch.example/a.mp4")).permitsChild(root.uri))
        for (link in listOf("//other.example/media.ts", "//user@watch.example/a", "//watch.example:9000/a",
            "file:///data/example", "data:text/plain,x", "http://watch.example/part", "a.ts#section")) {
            assertFalse(root.permitsChild(root.uri.resolve(link)))
        }
    }

    @Test fun rejectUnrelatedOrNonFileResources() {
        for (resource in listOf(
            "https://watch.example.evil.org/movie.mp4", "https://watch.example:444/video.mp4",
            "https://user:pass@watch.example/path.mp4", "https://watch.example/file.mp4#x",
            "blob:https://watch.example/id", "file:///a.mp4",
            "http://watch.example/movie.mp4", "https://other.example/movie.mp4",
            "https://watch.example/noext?name=video.mp4", "data:video/mp4,abc"
        )) assertNull(resource, direct(resource))
    }

    @Test fun loopbackOnlyWithinTheFixtureServer() {
        val local = "http://127.0.0.1:9881/"
        assertNotNull(DirectMedia.from(local, local + "a.mp4", NavigationPolicy.LOOPBACK))
        assertNull(DirectMedia.from(local, "http://127.0.0.1:9882/a.mp4", NavigationPolicy.LOOPBACK))
        assertNull(DirectMedia.from(local, local + "a.mp4", NavigationPolicy.HTTPS))
        assertNull(DirectMedia.from(page, "https://watch.example/a.mp4", NavigationPolicy.OFFLINE))
    }

    @Test fun resourceMustMatchTheExactObservedAuthority() {
        val policy = NavigationPolicy.HTTPS
        val observed = checkNotNull(MediaOrigin.external(page, "https://cdn.example", policy))
        val link = "https://cdn.example/movie.webm?ticket=A%2Fb"
        assertEquals("cdn.example", observed.authority)
        assertFalse(observed.toString().contains("cdn.example"))
        assertEquals(link, DirectMedia.from(page, link, policy, observed)?.uri?.toString())
        assertNull(DirectMedia.from(page, link, policy))
        for (resource in listOf(
            "https://cdn.example.extra/movie.webm", "https://cdn.example:8080/movie.mp4",
            "https://watch.example/video.mp4", "https://user@cdn.example/video.mp4",
            "http://cdn.example/movie.webm"
        )) assertNull(resource, DirectMedia.from(page, resource, policy, observed))
    }

    @Test fun onlyEligibleExternalAuthoritiesCanBeDisplayed() {
        for (origin in listOf(
            "https://watch.example:443", "https://cdn.example/path", "https://cdn.example?ticket=test",
            "https://cdn.example#test", "https://user@cdn.example", "https://cdn.example:8080",
            "http://cdn.example", "https://localhost", "https://127.0.0.1", "https://[::1]",
            "https://internal.lan", "https://files.local", "https://media.home.arpa"
        )) assertNull(origin, MediaOrigin.external(page, origin, NavigationPolicy.HTTPS))
    }

    @Test fun loopbackHandoffIsBoundToOneOtherTestPort() {
        val local = "http://127.0.0.1:9881/"
        val policy = NavigationPolicy.LOOPBACK
        val observed = checkNotNull(MediaOrigin.external(local, "http://127.0.0.1:9882", policy))
        assertNotNull(DirectMedia.from(local, "http://127.0.0.1:9882/video.webm", policy, observed))
        assertNull(DirectMedia.from(local, "http://127.0.0.1:9883/video.webm", policy, observed))
        assertNull(DirectMedia.from(local, "http://127.0.0.1:9882/video.webm", NavigationPolicy.HTTPS, observed))
    }
}
