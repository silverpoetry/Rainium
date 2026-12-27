package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class HomeHistoryTest {
    @Test fun firstDocumentCanReturnToLocalHomeAndResume() {
        val history = HomeHistory()
        assertTrue(history.onHome)
        assertFalse(history.back())
        assertFalse(history.forward())
        history.visit()
        assertFalse(history.onHome)
        assertTrue(history.back())
        assertTrue(history.onHome)
        assertFalse(history.back())
        assertTrue(history.forward())
        assertFalse(history.onHome)
    }

    @Test fun homeButtonPreservesBackDestinationAndDoesNotStack() {
        val history = HomeHistory()
        history.visit()
        history.home()
        history.home()
        assertTrue(history.onHome)
        assertFalse(history.forward())
        assertTrue(history.back())
        assertFalse(history.onHome)
        history.back()
        history.visit()
        assertFalse(history.hasNext)
    }
}
