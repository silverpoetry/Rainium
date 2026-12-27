package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class BrowserPromptTest {
    @Test fun inputLifetimeAndRepeatedReplies() {
        val values = mutableListOf<String?>()
        lateinit var prompt: BrowserPrompt
        prompt = BrowserPrompt("example.org", listOf("message"), "确定", "取消", null, false) { yes, _ ->
            values += prompt.input.takeIf { yes == true }
            prompt.answer(false, false)
        }.withInput("default")
        assertEquals("default", prompt.input)
        prompt.editInput("中文😀")
        prompt.editInput("a".repeat(BrowserPrompt.MAX_INPUT + 1))
        prompt.answer(true, false)
        prompt.answer(true, false)
        prompt.editInput("late")
        assertNull(prompt.input)
        assertEquals(listOf("中文😀"), values)
    }

    @Test fun dismissingDoesNotAcceptOrRetainInput() {
        val answers = mutableListOf<Boolean?>()
        val prompt = BrowserPrompt("title", emptyList(), "yes", "no", null, false) { yes, _ -> answers += yes }
            .withInput("sample")
        prompt.answer(null, false)
        prompt.answer(true, true)
        assertNull(prompt.input)
        assertEquals(listOf<Boolean?>(null), answers)
    }
}
