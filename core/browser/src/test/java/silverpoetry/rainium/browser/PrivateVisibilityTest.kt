package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.BrowserCommand.*
import silverpoetry.rainium.browser.BrowsingMode.*

class PrivateVisibilityTest {
    private val secret = TabInfo(TabId(), PRIVATE)
    private val state = WindowState(tabs = listOf(secret), selected = secret, address = "https://example.org/a")
    private val layout = HomeLayout(sites = listOf(HomeSite("Saved", state.address, "Folder")))
    private val bar = Toolbar.initial(ToolbarKind.PHONE)

    @Test fun existingProfilesShowAllThreeExplicitCollectionsByDefault() {
        val existing = BrowserOption.snapshot(emptyMap<String, Boolean>())
        assertEquals(PrivateVisibility(true, true, true), PrivateVisibility.from(existing::getValue))
        assertFalse(PrivateVisibility.from(BrowserOption.snapshot(mapOf("private_show_history" to 1))::getValue).history)
    }

    @Test fun privateVisibilityCoversAllCombinationsWithoutGrantingEditsOrRecording() {
        repeat(8) { mask ->
            val saved = BrowserOption.snapshot(mapOf("private_show_bookmarks" to (mask and 1 != 0),
                "private_show_history" to (mask and 2 != 0), "private_show_sites" to (mask and 4 != 0)))
            val access = PrivateVisibility.from(saved::getValue)
            val context = CommandContext(state, NavigationPolicy.HTTPS, true, true, access)
            assertEquals(mask and 1 != 0, context.enabled(BOOKMARKS))
            assertEquals(mask and 2 != 0, context.enabled(HISTORY))
            assertEquals(mask and 4 != 0, HomeBlock.SITES in layout.visible(true, access.sites))
            assertFalse(HomeBlock.SITES in layout.toggle(HomeBlock.SITES).visible(true, access.sites))
            assertTrue(HomeBlock.SITES in layout.visible(false, access.sites))
            assertFalse(context.enabled(SAVE_BOOKMARK))
            assertFalse(context.enabled(PIN_HOME))
            for (home in listOf(false, true)) {
                val list = bar.visibleMenu(home, PRIVATE, false, false, emptySet(), access)
                for (cmd in listOf(BOOKMARKS, HISTORY, SAVE_BOOKMARK, PIN_HOME))
                    assertEquals(context.enabled(cmd), MenuEntry.Tool(cmd) in list)
            }
        }
        assertNull(Bookmark.fromPage(state))
    }

    @Test fun savedPinsCannotGrantAccessAndPrivateActionsNeverAppearOnHome() {
        val allowed = "a".repeat(32)
        val blocked = "b".repeat(32)
        val pinned = bar.toggleMenuExtension(blocked)
        val installed = setOf(allowed, blocked)
        val policy = PrivateVisibility(extensionIds = setOf(allowed))
        fun shown(home: Boolean, access: PrivateVisibility) =
            pinned.visibleMenu(home, PRIVATE, false, false, installed, access).filterIsInstance<MenuEntry.Addon>()
        assertTrue(shown(false, PrivateVisibility()).isEmpty())
        assertEquals(listOf(MenuEntry.Addon(allowed)), shown(false, policy))
        assertTrue(shown(true, policy).isEmpty())
    }

    @Test fun nativeGrantRecordsFailClosedAndAllowRevocationOfDisabledExtensions() {
        val id = "a".repeat(32)
        val row = listOf(id, "Reader", "1.0")
        assertTrue(PrivateExtension.decode(row).isEmpty())
        assertTrue(PrivateExtension.decode(row + "unknown").isEmpty())
        assertFalse(PrivateExtension.decode(row + "blocked").single().allowed)
        assertFalse(PrivateExtension.decode(row + "unsupported").single().canChange)
        assertFalse(PrivateExtension.decode(row + "disabled").single().canChange)
        val disabled = PrivateExtension.decode(row + "disabled_allowed").single()
        assertTrue(disabled.canChange && disabled.allowed)
    }
}
