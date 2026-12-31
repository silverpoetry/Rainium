package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.BrowserCommand.*
import silverpoetry.rainium.browser.BrowsingMode.*

class BrowserCommandTest {
    @Test fun desktopConfirmationIsOneShotAndReleasesTheIcon() {
        var calls = 0
        val prompt = BrowserPrompt("添加", emptyList(), "添加", "取消", null, false) { _, _ -> calls++ }
            .withDesktopInstall("title", "icon", true)
        prompt.editInput("new")
        assertEquals("new", prompt.input)
        prompt.answer(true, false)
        prompt.answer(false, false)
        assertEquals(1, calls)
        assertNull(prompt.desktop)
        assertNull(prompt.input)
        assertNull(CertificateInfo.decode(byteArrayOf(1, 2, 3)))
    }

    private val first = TabInfo(TabId(), REGULAR)
    private val second = TabInfo(TabId(), REGULAR)
    private val secret = TabInfo(TabId(), PRIVATE)
    private val window = WindowState(
        tabs = listOf(first, secret, second), selected = first, address = "https://example.org/a",
    )
    private fun context(state: WindowState) = CommandContext(state, NavigationPolicy.HTTPS, true)

    @Test fun shareRequiresALiveWebPageAndIsAvailableOnBothToolbarSizes() {
        assertTrue(context(window).enabled(SHARE))
        assertTrue(context(window.copy(selected = secret)).enabled(SHARE))
        assertTrue(context(window.copy(loading = true, showProgress = false)).enabled(SHARE))
        for (blocked in listOf(window.copy(home = true), window.copy(selected = null),
            window.copy(loading = true, showProgress = true), window.copy(awaitingFirstFrame = true),
            window.copy(failure = PageFailure.RELOADABLE), window.copy(address = "chrome://extensions/"),
            window.copy(address = "https://user:pass@example.org/"), window.copy(extensionManager = true))) {
            assertFalse(context(blocked).enabled(SHARE))
        }
        assertTrue(SHARE in MenuPins().items)
        assertFalse(SHARE in MenuPins().toggle(SHARE).items)
        assertTrue(SHARE in Toolbar.choices)
    }

    @Test fun desktopShortcutsRequireAReadyPublicPageAndRespectCustomMenus() {
        assertTrue(context(window).enabled(PIN_DESKTOP))
        for (blocked in listOf(window.copy(home = true), window.copy(selected = secret), window.copy(loading = true),
            window.copy(awaitingFirstFrame = true), window.copy(address = "chrome://extensions/"))) {
            assertFalse(context(blocked).enabled(PIN_DESKTOP))
        }
        assertFalse(PIN_DESKTOP in MenuPins().visible(false, BrowsingMode.PRIVATE, true, true))
        assertEquals(MenuPins(), MenuPins.migrate(MenuPins.defaults - PIN_DESKTOP))
        val custom = MenuPins.defaults - PIN_DESKTOP - SHARE
        assertEquals(custom, MenuPins.migrate(custom).items)
    }

    @Test fun printingRequiresReadyContentAndNeverOverwritesCustomMenus() {
        assertTrue(context(window).enabled(PRINT))
        assertTrue(context(window.copy(selected = secret)).enabled(PRINT))
        for (blocked in listOf(window.copy(home = true), window.copy(selected = null), window.copy(loading = true),
            window.copy(awaitingFirstFrame = true), window.copy(address = "chrome://extensions/"))) {
            assertFalse(context(blocked).enabled(PRINT))
        }
        assertTrue(PRINT in MenuPins.migrate(MenuPins.defaults - PIN_DESKTOP - PRINT - OPEN_FILE).items)
        assertTrue(OPEN_FILE in MenuPins.migrate(MenuPins.defaults - PIN_DESKTOP - OPEN_FILE).items)
        assertTrue(context(window.copy(home = true)).enabled(OPEN_FILE))
        assertEquals(listOf(SITE, DOWNLOADS), MenuPins.migrate(listOf(SITE, DOWNLOADS)).items)
    }

    @Test fun privateMenuCanListAuthorizedActionsButCannotOpenCatalogs() {
        assertTrue(context(window).enabled(EXTENSIONS))
        assertTrue(context(window.copy(home = true)).enabled(EXTENSIONS))
        assertTrue(context(window.copy(selected = secret)).enabled(EXTENSIONS))
        assertFalse(context(window.copy(selected = secret)).hasExtensionCatalogs)
        assertFalse(context(window.copy(selected = null)).enabled(EXTENSIONS))
        assertFalse(CommandContext(window, NavigationPolicy.OFFLINE, false).enabled(EXTENSIONS))
        assertFalse(NavigationPolicy.HTTPS.accepts("chrome://extensions/"))
        assertFalse(NavigationPolicy.LOOPBACK.accepts("chrome://extensions/"))
        assertTrue(EXTENSIONS in MenuPins().items)
        assertFalse(EXTENSIONS in MenuPins().toggle(EXTENSIONS).items)
    }

    @Test fun failedDocumentNeverOffersSiteAccessOrFormReplay() {
        val safe = context(window.copy(failure = PageFailure.RELOADABLE))
        val form = context(window.copy(failure = PageFailure.RETURN_ONLY))
        assertTrue(safe.enabled(REFRESH))
        assertFalse(safe.enabled(SITE))
        assertFalse(form.enabled(REFRESH))
        assertFalse(form.enabled(SITE))
        assertTrue(form.enabled(CLOSE_TAB))
    }

    @Test fun persistedNamesAreUniqueAndUnknownKeysAreIgnored() {
        BrowserCommand.entries.forEach { assertSame(it, BrowserCommand.fromKey(it.key)) }
        assertNull(BrowserCommand.fromKey("old-action"))
    }

    @Test fun cyclingWrapsInsideTheCurrentMode() {
        assertEquals(second.id, context(window).neighbor(PREVIOUS_TAB))
        assertEquals(first.id, context(window.copy(selected = second)).neighbor(NEXT_TAB))
        val private = context(window.copy(selected = secret))
        assertNull(private.neighbor(NEXT_TAB))
        assertFalse(private.enabled(PREVIOUS_TAB))
        assertFalse(private.enabled(HISTORY))
        assertTrue(context(window).enabled(HISTORY))
    }

    @Test fun stopAndRefreshCannotSubstituteForEachOther() {
        val busy = context(window.copy(loading = true))
        assertTrue(busy.enabled(STOP))
        assertFalse(busy.enabled(REFRESH))
        assertFalse(busy.enabled(SITE))
        val idle = context(window)
        assertTrue(idle.enabled(REFRESH))
        assertFalse(idle.enabled(STOP))
        assertTrue(idle.enabled(SITE))
    }

    @Test fun homeAndFullscreenHideInapplicableActions() {
        val home = context(window.copy(home = true))
        assertTrue(home.enabled(HOME_SEARCH))
        assertFalse(home.enabled(SITE))
        assertFalse(home.enabled(REFRESH))
        val fullscreen = context(window.copy(fullscreen = true))
        assertEquals(listOf(BACK), BrowserCommand.entries.filter(fullscreen::enabled))
    }

    @Test fun noSelectionDoesNotExposeClosedTabCommands() {
        val empty = context(WindowState())
        listOf(CLOSE_TAB, NEXT_TAB, PREVIOUS_TAB, SITE, ADDRESS, HISTORY, REFRESH, STOP).forEach {
            assertFalse(empty.enabled(it))
        }
        assertTrue(empty.enabled(NEW_TAB))
        assertTrue(empty.enabled(NEW_PRIVATE))
    }
}
