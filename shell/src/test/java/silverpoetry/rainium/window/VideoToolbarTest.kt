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

    @Test fun previewKeepsHiddenSlotsAndOnlyAppliesOnCommit() {
        val original = VideoToolbar()
        val draft = VideoDraft(original)
        val changed = draft.copy(
            top = draft.top.toggle(VideoTool.PIP).toggle(VideoTool.MINI).move(2, 0),
            bottom = draft.bottom.move(3, 0).toggle(VideoTool.NEXT).toggle(VideoTool.PLAY),
            page = draft.page.toggle(VideoTool.PLAYER).toggle(VideoTool.BACK).move(3, 0),
        )
        assertEquals(original, draft.layout())
        assertEquals(listOf(VideoTool.MINI, VideoTool.SPEED), changed.layout().pinned)
        assertEquals(listOf(VideoTool.AUDIO, VideoTool.BACK, VideoTool.PLAY), changed.layout().bottom)
        assertEquals(listOf(VideoTool.BACK) + VideoToolbar.web, changed.layout().inline)
        assertEquals(listOf(VideoTool.MINI, VideoTool.SPEED, VideoTool.PIP),
            changed.top.toggle(VideoTool.PIP).visible)
        assertEquals(changed.layout(), VideoDraft(changed.layout()).layout())
    }

    @Test fun changingOrCancellingATimerInvalidatesTheOldAlarm() {
        val timer = PauseTimer(false)
        var pauses = 0
        timer.schedule(15, 100L)
        val first = timer.deadline
        assertEquals(900_100L, first)
        timer.schedule(30, 200L)
        timer.fire(first) { pauses++ }
        val second = timer.deadline
        timer.schedule(0, 300L)
        timer.fire(second) { pauses++ }
        assertEquals(0, pauses)
        timer.schedule(60, 400L)
        val third = timer.deadline
        repeat(2) { timer.fire(third) { pauses++ } }
        assertEquals(1, pauses)
        assertEquals(0L, timer.deadline)
        assertEquals(0, timer.preset)
    }
}
