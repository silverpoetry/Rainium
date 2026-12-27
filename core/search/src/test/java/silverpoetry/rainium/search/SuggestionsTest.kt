package silverpoetry.rainium.search

import org.junit.Assert.*
import org.junit.Test

class SuggestionsTest {
    @Test fun consentAndEditorStateAreRequired() {
        for (mask in 0..31) {
            val term = suggestionQuery("天气", mask and 1 != 0, mask and 2 != 0, mask and 4 != 0,
                mask and 8 != 0, mask and 16 != 0)
            assertEquals(if (mask == 3) "天气" else null, term)
        }
    }

    @Test fun addressAndNonQueryDataStayLocal() {
        fun candidate(value: String) = suggestionQuery(value, true, true, false, false, false)
        for (value in listOf("localhost", "https://example.org", "foo.local", "127.0.0.1:8000", "NAS:1234",
            "x@example.org", "file:///data", "https：//test", "token=abc", "0123456789", "a\nb", "a".repeat(81))) {
            assertNull(value, candidate(value))
        }
        assertEquals("Android 版本", candidate("Android 版本 "))
    }
}
