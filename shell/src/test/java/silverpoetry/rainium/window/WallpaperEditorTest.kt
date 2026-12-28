package silverpoetry.rainium.window

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.*

class WallpaperEditorTest {
    private val mountains = WallpaperStyle(artwork = WallpaperSet.MOUNTAINS)
    private val photo = WallpaperStyle(picture = "a".repeat(32), horizontal = 17, shade = 32)
    private val original = HomeLayout(style = HomeStyle(regular = photo, clockSize = 74))

    @Test fun tappingClockOpensOnlyClockControlsAndNeverEditsTheWallpaper() {
        val session = HomeEditSession(original)
        session.inspect(HomeBlock.CLOCK)
        assertEquals(HomeSheet.CLOCK, session.sheet)
        assertEquals(original, session.draft)
        assertFalse(session.canUndo)
        session.show(null)
        session.inspect(HomeBlock.SEARCH)
        assertEquals(HomeSheet.BLOCKS, session.sheet)
    }

    @Test fun mixedPairAndUndoKeepTheOtherPictureAndClock() {
        val session = HomeEditSession(original)
        session.editingPrivate = true
        session.applyWallpaper(mountains)
        assertEquals(photo, session.draft.style.wallpaper(false))
        assertEquals(mountains, session.draft.style.wallpaper(true))
        assertEquals(74, session.draft.style.clockSize)
        session.editingPrivate = false
        session.applyWallpaper(mountains)
        assertTrue(session.draft.style.wallpaperKeys.isEmpty())
        session.undo()
        assertEquals(setOf(photo.picture), session.draft.style.wallpaperKeys)
        assertEquals(mountains, session.draft.style.incognito)
        session.undo()
        assertEquals(original, session.draft)
    }

    @Test fun privateFramingOnlyAppliesOnConfirmationAndReturnsToGallery() {
        val session = HomeEditSession(original)
        val night = photo.copy(picture = "b".repeat(32), credit = "Bing")
        session.editingPrivate = true
        session.startFraming(night)
        assertTrue(session.framingPrivate)
        session.finishFraming(false)
        assertEquals(original, session.draft)
        assertFalse(session.canUndo)
        assertFalse(session.framingPrivate)
        assertEquals(HomeSheet.WALLPAPER, session.sheet)
        session.startFraming(night)
        session.framing = night.copy(vertical = 82)
        session.finishFraming(true)
        assertEquals(night.copy(vertical = 82), session.draft.style.incognito)
        assertEquals(photo, session.draft.style.regular)
        assertEquals(setOf(photo.picture, night.picture), session.draft.style.wallpaperKeys)
        session.undo()
        assertEquals(original, session.draft)
    }

    @Test fun bingPreviewStaysOnTheSameDayWhenCancellingCrop() {
        val session = HomeEditSession(original)
        session.editingPrivate = true
        session.show(HomeSheet.BING)
        val gallery = requireNotNull(session.bing)
        gallery.index = 3
        session.startFraming(mountains)
        session.finishFraming(false)
        assertSame(gallery, session.bing)
        assertEquals(3, session.bing?.index)
        assertEquals(HomeSheet.BING, session.sheet)
        assertFalse(session.canUndo)
        session.startFraming(mountains)
        session.finishFraming(true)
        assertEquals(HomeSheet.WALLPAPER, session.sheet)
        assertTrue(session.editingPrivate)
        assertEquals(mountains, session.draft.style.incognito)
        assertEquals(photo, session.draft.style.regular)
        assertNull(session.bing)
    }

    @Test fun differentModesNeverAliasAnImportedFile() {
        assertThrows(IllegalArgumentException::class.java) { original.style.withWallpaper(true, photo) }
        assertEquals(WallpaperStyle(), original.style.incognito)
    }
}
