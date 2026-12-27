package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class ShortcutIconTest {
    private val item = HomeSite("第一站", "https://example.org/a", "", ShortcutIcon.Letter(ShortcutTone.JADE))
    private val other = HomeSite("第二站", "https://example.org/b", "", ShortcutIcon.Picture("7b".repeat(32)))

    @Test fun iconIsBoundToOneShortcutNotTheOrigin() {
        val original = HomeLayout(sites = listOf(item, other))
        val moved = original.moveTile(1, 0)
        val edited = moved.putSite(0, other.copy(name = "新名称", folder = "个人"))!!
        assertEquals(other.icon, edited.sites[0].icon)
        assertEquals(item, edited.sites[1])
        assertEquals(original.pictureKeys, edited.pictureKeys)
        assertEquals(setOf("7b".repeat(32)), edited.pictureKeys)
        assertEquals(emptySet<String>(), edited.removeSite(0).pictureKeys)
        assertSame(item.icon, original.pin(item.copy(icon = ShortcutIcon.Automatic))!!.sites[0].icon)
    }

    @Test fun allPicturesAreBoundedFileIdentifiers() {
        for (invalid in listOf("", "../history.db", "A".repeat(64), "a".repeat(63), "1".repeat(64) + "\n")) {
            assertThrows(IllegalArgumentException::class.java) { ShortcutIcon.Picture(invalid) }
        }
        val picture = other.icon
        assertEquals(1, HomeLayout(sites = listOf(item.copy(icon = picture), other)).pictureKeys.size)
    }

    @Test fun initialIsReadableAndNeverSplitsAPair() {
        assertEquals("Z", shortcutInitial("  Z-Library"))
        assertEquals("站", shortcutInitial("【站点】"))
        assertEquals("📷", shortcutInitial("📷相册"))
        assertEquals("E\u0301", shortcutInitial("e\u0301té"))
        assertEquals("·", shortcutInitial("{"))
        assertEquals("略", shortcutInitial("...略"))
        assertEquals("I", shortcutInitial("i"))
    }
}
