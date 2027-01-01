package silverpoetry.rainium.window

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.VideoAction
import silverpoetry.rainium.browser.VideoPreferences

class VideoToolbarTest {
    @Test fun eachCommandHasOnlyOneDestinationAtEveryWidth() {
        val supported = VideoToolbar.header
        for (system in listOf(false, true)) for (mini in listOf(false, true)) {
            val enabled = supported.filterNot { (it == VideoTool.PIP && !system) || (it == VideoTool.MINI && !mini) }
            for (mask in 0 until (1 shl supported.size)) {
                val pins = supported.filterIndexed { i, _ -> mask and (1 shl i) != 0 }.reversed()
                for (slots in 0..4) {
                    val result = VideoToolbar(pinned = pins).layout(system, mini, slots)
                    assertEquals(pins.filter { it in enabled }.take(slots), result.bar)
                    assertEquals(enabled.toSet(), (result.bar + result.quick).toSet())
                    assertEquals(enabled.size, result.bar.size + result.quick.size)
                    assertTrue(result.quick.none { it in VideoToolbar.transport })
                }
            }
        }
    }

    @Test fun invalidSettingsCannotRemoveRequiredControlsOrMultiplyButtons() {
        val layout = VideoToolbar.read(mapOf(VideoPreferences.TOOLS to "PIP,PIP,PLAY",
            VideoPreferences.INLINE_TOOLS to "PLAY", VideoPreferences.TRANSPORT to "BACK,PLAY,PLAY,UNKNOWN"))
        assertEquals(listOf(VideoTool.PIP), layout.pinned)
        assertEquals(VideoToolbar.web, layout.inline)
        assertEquals(listOf(VideoTool.BACK, VideoTool.PLAY), layout.bottom)
        assertTrue(VideoTool.PLAY in VideoToolbar.read(mapOf(VideoPreferences.TRANSPORT to "")).bottom)
        assertEquals(300, VideoAction.speeds.last().percent)
        assertEquals(300, VideoAction.holdSpeeds.last().percent)
        assertTrue(VideoAction.holdSpeeds.all { it.percent > 100 })
    }
}
