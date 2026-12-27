package silverpoetry.rainium.window

import android.view.KeyEvent.*
import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.BrowserCommand.*
import silverpoetry.rainium.browser.BrowsingMode.*

class BrowserShortcutTest {
    @Test fun controlTRespectsPrivateMode() {
        assertEquals(NEW_PRIVATE, shortcut(KEYCODE_T, META_CTRL_ON or META_CTRL_LEFT_ON, PRIVATE))
        assertEquals(NEW_TAB, shortcut(KEYCODE_T, META_CTRL_ON, REGULAR))
        assertEquals(NEW_PRIVATE, shortcut(KEYCODE_N, META_CTRL_ON or META_SHIFT_ON, REGULAR))
    }

    @Test fun browserKeysRespectModifiers() {
        assertEquals(FORWARD, shortcut(KEYCODE_FORWARD, 0, REGULAR))
        assertEquals(FIND, shortcut(KEYCODE_F, META_CTRL_ON, PRIVATE))
        assertEquals(DOWNLOADS, shortcut(KEYCODE_J, META_CTRL_ON, REGULAR))
        assertEquals(REFRESH, shortcut(KEYCODE_F5, 0, REGULAR))
        assertNull(shortcut(KEYCODE_F, 0, REGULAR))
        assertNull(shortcut(KEYCODE_J, META_ALT_ON, REGULAR))
    }

    @Test fun onlyExactChordsAreReserved() {
        assertNull(shortcut(KEYCODE_W, 0, REGULAR))
        assertNull(shortcut(KEYCODE_W, META_CTRL_ON or META_ALT_ON, REGULAR))
        assertNull(shortcut(KEYCODE_W, META_CTRL_ON or META_SHIFT_ON, REGULAR))
        assertEquals(PREVIOUS_TAB, shortcut(KEYCODE_TAB, META_CTRL_ON or META_SHIFT_ON, PRIVATE))
        assertEquals(FORWARD, shortcut(KEYCODE_DPAD_RIGHT, META_ALT_ON or META_ALT_RIGHT_ON, REGULAR))
    }
}
