package silverpoetry.rainium.chromium

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import silverpoetry.rainium.browser.VideoChoice
import java.util.UUID

class VideoTargetTest {
    private val preview = VideoChoice(UUID.randomUUID(), 0, "同一标题", 10, true)
    private val main = VideoChoice(UUID.randomUUID(), 1, "同一标题", 300, true)
    private val both = listOf(preview, main)

    @Test fun audiblePlaybackWinsOverAnEarlierMutedPreview() {
        assertEquals(main.key, videoTarget(both, preview.key, null, setOf(main.key)))
    }

    @Test fun preserveSelectionAcrossReorderAndPause() {
        assertEquals(main.key, videoTarget(both, main.key, null, emptySet()))
        val paused = main.copy(index = 0, playing = false)
        val rows = listOf(paused, preview.copy(index = 1))
        assertEquals(main.key, videoTarget(rows, main.key, main.key, setOf(preview.key)))
        assertEquals(preview.key, videoTarget(rows, main.key, null, emptySet()))
    }

    @Test fun removedOrReplacedMediaCannotKeepItsSelection() {
        val replaced = main.copy(key = UUID.randomUUID(), playing = false)
        assertEquals(preview.key, videoTarget(listOf(preview, replaced), main.key, main.key, emptySet()))
        assertNull(videoTarget(listOf(replaced), main.key, main.key, emptySet()))
    }

    @Test fun doNotSurfaceUnplayedMediaUntilExplicitlySelected() {
        val rows = listOf(main.copy(playing = false))
        assertNull(videoTarget(rows, null, null, emptySet()))
        assertEquals(main.key, videoTarget(rows, main.key, null, emptySet()))
    }
}
