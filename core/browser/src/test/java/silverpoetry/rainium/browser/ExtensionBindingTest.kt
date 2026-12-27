package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class ExtensionBindingTest {
    private val source = ExtensionShortcut("a".repeat(32), "Colors", TabId(), "https://example.org/", 3, 10)

    @Test fun changingArtworkOrCaptionDoesNotInvalidateAnOpenPopup() {
        val repaint = source.copy(title = "Other color", iconRevision = 11)
        assertTrue(repaint.sameAction(source))
        assertTrue(source.sameAction(repaint))
        assertNotEquals(source, repaint)
    }

    @Test fun reloadOtherTabDifferentExtensionAndHomeCannotAdoptTheOldPopup() {
        for (replacement in listOf(
            source.copy(document = source.document + 1),
            source.copy(pageInstance = source.pageInstance + 1),
            source.copy(owner = TabId()),
            source.copy(id = "b".repeat(32)),
            source.copy(address = "https://example.org/next"),
            source.copy(address = ""),
        )) {
            assertFalse(source.sameAction(replacement))
            assertFalse(replacement.sameAction(source))
        }
        val home = source.copy(address = "")
        assertFalse(home.sameAction(home))
    }
}
