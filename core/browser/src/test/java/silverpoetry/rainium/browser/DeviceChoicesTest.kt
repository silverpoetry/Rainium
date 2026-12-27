package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class DeviceChoicesTest {
    @Test fun neverAutoSelectEvenWhenThereIsOnlyOneDevice() {
        val choices = DeviceChoices()
        choices.add("first", "Cable")
        choices.ready()
        val results = mutableListOf<String?>()
        val prompt = BrowserPrompt.usb("https://example.test", choices, results::add)
        assertFalse(choices.state.scanning)
        assertNull(choices.state.selected)
        prompt.answer(true, false)
        assertEquals(listOf<String?>(null), results)
    }

    @Test fun unplugReinsertAndRenameClearTheSelection() {
        val choices = DeviceChoices()
        val frames = mutableListOf<DeviceChoices.State>()
        choices.observe(frames::add)
        choices.add("a", "Pad")
        choices.add("b", "Pad")
        choices.select("b")
        choices.remove("a")
        assertEquals("b", frames.last().selected)
        choices.remove("b")
        choices.add("b", "Pad")
        assertNull(frames.last().selected)
        choices.select("b")
        choices.add("b", "Keyboard")
        assertNull(frames.last().selected)
        choices.select("unknown")
        assertNull(choices.result())
    }

    @Test fun completionAndCancellationAreOneShot() {
        val results = mutableListOf<String?>()
        val choices = DeviceChoices()
        val prompt = BrowserPrompt.usb("https://example.test", choices, results::add)
        choices.add("a", "Example\u202e\n")
        choices.add("b", null)
        assertEquals(listOf("Example", "USB 设备"), choices.state.items.map { it.label })
        choices.select("a")
        prompt.answer(true, false)
        prompt.answer(true, false)
        choices.add("c", "Should be ignored")
        assertEquals(listOf("a"), results)
        assertTrue(choices.state.items.isEmpty())
        val cancelled = BrowserPrompt.usb("https://example.test", DeviceChoices(), results::add)
        cancelled.invalidate()
        cancelled.answer(true, false)
        assertEquals(listOf("a"), results)
    }
}
