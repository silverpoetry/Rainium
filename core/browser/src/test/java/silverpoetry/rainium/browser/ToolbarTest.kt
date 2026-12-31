package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.BrowserCommand.*

class ToolbarTest {
    @Test fun swipeIsIndependentOfPressAndCanBeDisabled() {
        val bar = Toolbar.initial(ToolbarKind.PHONE)
        assertEquals(mapOf(ADDRESS to TABS), bar.swipes)
        assertTrue(Toolbar.initial(ToolbarKind.TABLET).swipes.isEmpty())
        val changed = bar.bindSwipe(ADDRESS, null).bindSwipe(HOME, HISTORY).bindSwipe(MENU, BOOKMARKS)
        assertEquals(mapOf(HOME to HISTORY, MENU to BOOKMARKS), changed.resetOrder().swipes)
        assertEquals(bar.holds, changed.holds)
        assertTrue(bar.bindSwipe(ADDRESS, null).swipes.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { bar.bindSwipe(HOME, HOME) }
        assertEquals(BACK, bar.bindSwipe(MENU, BACK).swipes[MENU])
        for (command in Toolbar.shortcuts - MENU) {
            assertEquals(command, bar.bindSwipe(MENU, command).swipes[MENU])
            assertEquals(command, bar.bind(MENU, command).holds[MENU])
            assertEquals(command, bar.dock.bind(MENU, command).holds[MENU])
        }
        assertThrows(IllegalArgumentException::class.java) { bar.bindSwipe(MENU, STOP) }
    }
    private val phone = Toolbar.defaults(ToolbarKind.PHONE)
    private val tablet = Toolbar.defaults(ToolbarKind.TABLET)

    @Test fun pinsPersistInOrderAndFilterUnavailableExtensions() {
        val actions = ('a'..'d').map { ExtensionShortcut(it.toString().repeat(32), it.toString(), TabId(), "https://example.org/") }
        val (a, b, c, d) = actions.map { it.id }
        assertEquals(listOf(b), phone.toggleExtension(a).toggleExtension(b).extensions)
        assertEquals(phone, phone.toggleExtension(a).toggleExtension(a))
        val bar = tablet.toggleExtension(b).toggleExtension(a).toggleExtension(c)
        assertEquals(listOf(b, a, c), bar.fittedExtensions(780, actions).map { it.id })
        assertEquals(listOf(a, c), bar.fittedExtensions(780, actions.filterNot { it.id == b }).map { it.id })
        assertTrue(bar.fittedExtensions(780, emptyList()).isEmpty())
        assertThrows(IllegalArgumentException::class.java) { bar.toggleExtension(d) }
        assertThrows(IllegalArgumentException::class.java) { tablet.copy(extensions = listOf(a, a)) }
        assertThrows(IllegalArgumentException::class.java) { phone.toggleExtension("https://example.org/") }
        assertThrows(IllegalArgumentException::class.java) { tablet.toggleExtension("q".repeat(32)) }
    }

    @Test fun pinsLeaveSpaceForBackAndAddressOnSmallScreens() {
        val item = ExtensionShortcut("a".repeat(32), "Test", TabId(), "https://example.org/")
        val bar = phone.toggleExtension(item.id)
        for (dp in 232..640) {
            val pins = bar.fittedExtensions(dp, listOf(item))
            val visible = bar.visible(dp - pins.size * 48)
            assertTrue(visible.containsAll(Toolbar.anchors + BACK))
            assertTrue((visible.size - 1 + pins.size) * 48 + 88 <= dp)
            assertEquals(dp >= 280, pins.isNotEmpty())
        }
    }

    @Test fun windowsHaveSeparateDefaults() {
        assertEquals(listOf(BACK, FORWARD, MENU, ADDRESS, TABS, HOME), phone.buttons)
        assertEquals(listOf(BACK, FORWARD, REFRESH, HOME, ADDRESS, TABS, MENU), tablet.buttons)
        assertEquals(NEW_TAB, phone.holds[TABS])
        assertEquals(SITE, tablet.holds[ADDRESS])
        assertEquals(SITE, phone.holds[ADDRESS])
        assertEquals(SITE, phone.dock.holds[ADDRESS])
    }

    @Test fun moveAndReplaceWithoutLosingOtherBindings() {
        val edited = phone.bind(FORWARD, NEXT_TAB).move(FORWARD, 1)
        assertEquals(NEXT_TAB, edited.holds[FORWARD])
        val updated = edited.toggle(FORWARD).toggle(HISTORY)
        assertFalse(FORWARD in updated.holds)
        assertEquals(NEW_TAB, updated.holds[TABS])
        assertEquals(HISTORY, updated.buttons.last())
        assertFalse(HISTORY in phone.buttons)
        assertFalse(HISTORY in tablet.buttons)
    }

    @Test fun cannotRemoveEssentialActionsOrInstallBrokenShortcuts() {
        Toolbar.anchors.forEach { action ->
            assertThrows(IllegalArgumentException::class.java) { phone.toggle(action) }
        }
        assertThrows(IllegalArgumentException::class.java) { phone.bind(HOME, HOME) }
        assertThrows(IllegalArgumentException::class.java) { phone.bind(HISTORY, TABS) }
        assertThrows(IllegalArgumentException::class.java) { phone.toggle(NEW_TAB) }
        assertThrows(IllegalArgumentException::class.java) { tablet.copy(buttons = tablet.buttons + MENU) }
    }

    @Test fun narrowFitIsTemporaryAndDoesNotReorderVisibleActions() {
        val edited = phone.move(MENU, -1)
        for (dp in 200..480) {
            val visible = edited.visible(dp)
            assertTrue(visible.containsAll(Toolbar.anchors))
            assertEquals(edited.buttons.filter { it in visible }, visible)
            assertTrue((visible.size - 1) * 48 + 88 <= dp)
        }
        assertEquals(edited.buttons, edited.visible(352))
        assertEquals(listOf(BACK, MENU, ADDRESS, TABS, HOME), edited.visible(312))
    }

    @Test fun orderResetPreservesCustomizedButtonsAndUnrelatedSettings() {
        for (initial in listOf(phone, tablet)) {
            val custom = initial.replace(FORWARD, HISTORY).bind(HISTORY, NEW_TAB)
                .copy(autoHide = !initial.autoHide, pins = MenuPins(emptyList()), extensions = listOf("a".repeat(32)))
                .move(MENU, -1)
            val reset = custom.resetOrder()
            assertEquals(custom.buttons.toSet(), reset.buttons.toSet())
            assertEquals(custom, reset.copy(buttons = custom.buttons))
            assertEquals(reset, reset.resetOrder())
            assertEquals(HISTORY, reset.buttons.last())
        }
    }

    @Test fun changingOneSlotNeverReassignsTheOldHoldOrRemovesAnchors() {
        val changed = phone.bind(FORWARD, NEW_TAB).replace(FORWARD, BOOKMARKS)
        assertEquals(BOOKMARKS, changed.buttons[1])
        assertFalse(BOOKMARKS in changed.holds)
        assertEquals(phone.holds, changed.holds)
        assertThrows(IllegalArgumentException::class.java) { phone.replace(ADDRESS, HISTORY) }
        assertThrows(IllegalArgumentException::class.java) { phone.replace(HOME, BACK) }
    }
}
