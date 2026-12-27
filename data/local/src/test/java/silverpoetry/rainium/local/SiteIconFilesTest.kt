package silverpoetry.rainium.local

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import silverpoetry.rainium.browser.HomeSite
import silverpoetry.rainium.browser.IconOrigin
import silverpoetry.rainium.browser.ShortcutIcon
import silverpoetry.rainium.browser.ShortcutTone

class SiteIconFilesTest {
    @get:Rule val folder = TemporaryFolder()
    private val first = HomeSite("One", "https://site.example/a?q=private#item", "Group")
    private val second = HomeSite("Two", "https://SITE.example:443/b")
    private val origin = checkNotNull(IconOrigin.from(first.url))
    private val other = checkNotNull(IconOrigin.from("https://site.example:8443"))
    private val cache get() = File(folder.root, "cache")
    private val home get() = File(folder.root, "home")

    private fun store() = SiteIconFiles(cache, home,
        { file -> file.takeIf { it.isFile }?.readText()?.takeIf { it.isNotBlank() } },
        { file, value -> file.parentFile!!.mkdirs(); file.writeText(value) },
    )

    @Test fun onlyAutomaticSitesShareAnOriginIncludingFolderMembers() {
        val picture = first.copy(url = "https://pic.example/", icon = ShortcutIcon.Picture("1".repeat(64)))
        val letter = first.copy(url = "https://text.example/", icon = ShortcutIcon.Letter(ShortcutTone.JADE))
        val sites = listOf(first, picture, letter, second)
        assertEquals(mapOf(origin to first.url), automaticSites(sites))
        assertEquals(mapOf(origin to second.url), automaticSites(sites.drop(1)))
        assertTrue(automaticSites(listOf(picture, letter)).isEmpty())
    }

    @Test fun upgradeThenClearAndRestartPreservesOnlyPinnedArtwork() {
        val files = store()
        cache.mkdirs()
        // The pre-upgrade Android cache uses SHA-256 with URL-safe, unpadded Base64.
        File(cache, "ww1BB0dqB6imFUl4A50KeReO-pYdDxImbfKo42-YcGY.png").writeText("old")
        files.save(other, "unrelated", pinned = false)
        files.retain(setOf(origin))
        assertEquals("old", files.load(origin, pinned = true))
        files.clear()
        assertTrue(cache.listFiles()!!.isEmpty())
        val restarted = store()
        assertEquals("old", restarted.load(origin, pinned = true))
        assertNull(restarted.load(other, pinned = false))
        assertNull(restarted.load(other, pinned = true))
        assertNull(restarted.load(origin, pinned = false))
        assertEquals("ww1BB0dqB6imFUl4A50KeReO-pYdDxImbfKo42-YcGY.png", home.list()!!.single())
    }

    @Test fun refreshedIconSurvivesUntilLastAutomaticShortcutIsRemoved() {
        val files = store()
        files.save(origin, "v1", pinned = false)
        files.load(origin, pinned = true)
        files.save(origin, "v2", pinned = true)
        files.retain(automaticSites(listOf(second)).keys)
        assertEquals("v2", store().load(origin, pinned = true))
        files.clear()
        files.retain(automaticSites(listOf(second.copy(icon = ShortcutIcon.Letter(ShortcutTone.JADE)))).keys)
        assertNull(store().load(origin, pinned = true))
        assertTrue(home.listFiles()!!.isEmpty())
    }

    @Test fun corruptOrMissingEntriesDoNotBlockRecovery() {
        val files = store()
        files.save(origin, "", pinned = true)
        files.save(origin, "", pinned = false)
        assertNull(files.load(origin, pinned = true))
        files.save(origin, "valid", pinned = false)
        assertEquals("valid", files.load(origin, pinned = true))
        files.clear()
        assertEquals("valid", store().load(origin, pinned = true))
    }

    @Test fun browsingEvictionDoesNotApplyToHome() {
        val files = store()
        files.save(origin, "saved", pinned = true)
        repeat(257) { index ->
            files.save(checkNotNull(IconOrigin.from("https://host$index.example/")), "temp", pinned = false)
        }
        assertEquals(256, cache.listFiles()!!.size)
        assertEquals("saved", store().load(origin, pinned = true))
    }
}
