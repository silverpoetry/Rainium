package silverpoetry.rainium.window

import org.junit.Assert.*
import org.junit.Test

class MediaCardTest {
    @Test fun prefersTheSelectedFilmAndFallsBackToPageAndOrigin() {
        assertEquals("The film", mediaLabel("  The\n film  ", "The news", "example.org"))
        assertEquals("The news", mediaLabel("Video player", "The news", "example.org"))
        assertEquals("example.org", mediaLabel(null, "网页视频", "example.org"))
        assertEquals("视频", mediaLabel(null, "", null))
    }

    @Test fun linksTokensAndControlCharactersAreNotPublished() {
        val link = "https://media.example.org/movie.mp4?token=hidden"
        assertEquals("News", mediaLabel(link, "News", "example.org"))
        assertEquals("example.org", mediaLabel("clip?key=hidden", link, "example.org"))
        assertEquals("a b", mediaLabel("a\u202Eb", "", null))
        assertEquals("x".repeat(139), mediaLabel("x".repeat(139) + "🎬", "", null))
    }
}
