package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class HttpLoginTest {
    @Test fun explicitChoiceAndSubmissionAreSeparate() {
        var count = 0
        val login = HttpLogin { name, value ->
            assertEquals("name", name)
            assertEquals("value", value)
            count++
        }
        val events = mutableListOf<Boolean>()
        val observer = login.observe { events.add(it) }
        login.suggest("name", "value")
        assertFalse(login.toString().contains("value"))
        login.useSuggestion { user, secret ->
            assertEquals("name", user)
            assertEquals("value", secret)
        }
        assertEquals(0, count)
        login.submit("name", "value")
        login.suggest("late", "late")
        login.submit("late", "late")
        login.cancel()
        assertEquals(1, count)
        assertEquals(listOf(false, true, false), events)
        observer.close()
    }

    @Test fun lateAutofillCannotReviveCancelledOrWithdrawnChallenge() {
        var count = 0
        for (invalidated in listOf(false, true)) {
            val login = HttpLogin { name, secret ->
                assertNull(name)
                assertNull(secret)
                count++
            }
            val request = BrowserPrompt.authenticate("test", login)
            login.suggest("first", "secret")
            if (invalidated) request.invalidate() else request.answer(null, false)
            assertNull(request.authentication)
            login.suggest("late", "secret")
            login.useSuggestion { _, _ -> fail() }
            login.submit("x", "y")
        }
        assertEquals(1, count)
    }
}
