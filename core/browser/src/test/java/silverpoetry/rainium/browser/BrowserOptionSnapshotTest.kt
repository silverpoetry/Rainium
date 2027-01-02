package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class BrowserOptionSnapshotTest {
    @Test fun navigationDefaultsKeepExistingBehavior() {
        val options = BrowserOption.snapshot(emptyMap<String, Any>())
        assertEquals(true, options[BrowserOption.SWIPE_UP])
        assertEquals(true, options[BrowserOption.HOME_EDIT])
        assertEquals(false, options[BrowserOption.HOME_EDIT_LEFT])
        assertEquals(false, options[BrowserOption.LIQUID_BAR])
        assertEquals(false, BrowserOption.snapshot(mapOf("toolbar_swipe_up" to false))[BrowserOption.SWIPE_UP])
    }
    @Test fun defaultsMissingValuesAndStoredFalseStayDistinct() {
        val options = BrowserOption.entries
        val defaults = BrowserOption.snapshot(emptyMap<String, Any>())
        assertEquals(options.associateWith { it.initial }, defaults)
        assertTrue(BrowserOption.snapshot(mapOf("unknown" to true), includeDefaults = false).isEmpty())
        val valid = options.associate { it.key to !it.initial }
        assertEquals(options.associateWith { !it.initial }, BrowserOption.snapshot(valid))
    }

    @Test fun invalidSettingsCannotEnableCapabilitiesOrOverwriteOtherValues() {
        val data = mapOf("media_details" to 1, "media_artwork" to "true", "video_pip_automatic" to listOf(true),
            "new_tab_desktop" to true, "unrelated" to "keep")
        val stored = BrowserOption.snapshot(data, includeDefaults = false)
        assertEquals(mapOf(BrowserOption.DETAILS to false, BrowserOption.ARTWORK to false,
            BrowserOption.AUTO_PIP to false, BrowserOption.DESKTOP to true), stored)
        assertEquals(true, BrowserOption.snapshot(data)[BrowserOption.BACKGROUND])
        assertEquals("keep", data["unrelated"])
    }

    @Test fun webTopDefaultsToImmersiveButHonorsStoredChoice() {
        val top = BrowserOption.WEB_TOP_UNDERLAY
        val old = mapOf(BrowserOption.DOCK_BLUR.key to true, BrowserOption.MIUIX.key to true)
        assertTrue(BrowserOption.snapshot(emptyMap<String, Boolean>()).getValue(top))
        assertTrue(BrowserOption.snapshot(old).getValue(top))
        assertFalse(BrowserOption.snapshot(old + (top.key to false)).getValue(top))
        assertFalse(BrowserOption.snapshot(mapOf(top.key to "true")).getValue(top))
        assertTrue(BrowserOption.snapshot(old + (top.key to true)).getValue(top))
        assertFalse(BrowserOption.snapshot(old, includeDefaults = false).containsKey(top))
    }

    @Test fun bottomUpTabsAreOptInAndIndependentOfListStyle() {
        val bottom = BrowserOption.TABS_FROM_BOTTOM
        for (list in listOf(false, true)) {
            val old = mapOf(BrowserOption.TAB_LIST.key to list)
            assertFalse(BrowserOption.snapshot(old).getValue(bottom))
            val enabled = BrowserOption.snapshot(old + (bottom.key to true))
            assertTrue(enabled.getValue(bottom))
            assertEquals(list, enabled.getValue(BrowserOption.TAB_LIST))
        }
    }

    @Test fun resetKeysAreUniqueAndBelongToOnlyOneGroup() {
        val options = BrowserOption.entries
        assertEquals(options.size, options.map { it.key }.distinct().size)
        assertFalse(BrowserOption.WEB_VIBRATION.initial)
        assertFalse(BrowserOption.snapshot(mapOf("web_vibration" to "true")).getValue(BrowserOption.WEB_VIBRATION))
        assertTrue(BrowserOption.AUTO_DARK.initial)
        assertEquals(setOf(BrowserOption.MIUIX, BrowserOption.DOCK_BLUR, BrowserOption.COMPACT_TOP,
            BrowserOption.WIDE_BOTTOM, BrowserOption.TAB_LIST, BrowserOption.TABS_FROM_BOTTOM, BrowserOption.LIQUID_BAR,
            BrowserOption.STRONG_GLASS_BLUR, BrowserOption.SWIPE_UP,
            BrowserOption.HOME_EDIT, BrowserOption.HOME_EDIT_LEFT, BrowserOption.WEB_TOP_UNDERLAY),
            options.filter { it.resetGroup == ResetGroup.APPEARANCE }.toSet())
        assertEquals(setOf(BrowserOption.PRIVATE_BOOKMARKS, BrowserOption.PRIVATE_HISTORY, BrowserOption.PRIVATE_SITES,
            BrowserOption.KEEP_PRIVATE, BrowserOption.RESTORE_TABS,
            BrowserOption.DESKTOP, BrowserOption.WEB_VIBRATION, BrowserOption.AUTO_DARK, BrowserOption.SYSTEM_ZOOM,
                BrowserOption.SAVE_HISTORY, BrowserOption.SAVE_SEARCH_HISTORY, BrowserOption.SUGGEST_HISTORY,
            BrowserOption.SUGGEST_BOOKMARKS, BrowserOption.SUGGEST_TABS),
            options.filter { it.resetGroup == ResetGroup.WEB }.toSet())
        assertEquals(setOf(ResetGroup.VIDEO, ResetGroup.WEB, ResetGroup.APPEARANCE), options.map { it.resetGroup }.toSet())
    }

    @Test fun privateStartMarkerIsExcludedFromOptionSnapshots() {
        val raw = mapOf(BrowserOption.ACTIVE_PRIVATE_KEY to true, BrowserOption.KEEP_PRIVATE.key to false,
            BrowserOption.RESTORE_TABS.key to false)
        val stored = BrowserOption.snapshot(raw, includeDefaults = false)
        assertEquals(mapOf(BrowserOption.KEEP_PRIVATE to false, BrowserOption.RESTORE_TABS to false), stored)
        assertTrue(BrowserOption.KEEP_PRIVATE.initial)
        assertTrue(BrowserOption.RESTORE_TABS.initial)
    }
}
