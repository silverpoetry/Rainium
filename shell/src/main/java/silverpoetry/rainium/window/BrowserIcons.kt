package silverpoetry.rainium.window

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.QrCode
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import silverpoetry.rainium.browser.BrowserCommand
import silverpoetry.rainium.browser.BrowserCommand.*
import silverpoetry.rainium.design.R as Glyphs

/** Also used when Android resolves a pinned or dynamic launcher shortcut. */
fun tabShortcutGlyph(incognito: Boolean): Int = (if (incognito) NEW_PRIVATE else NEW_TAB).glyph

/** Toolbar, menu and button editor share the same 24-unit drawings. */
internal val BrowserCommand.glyph: Int get() = when (this) {
    BACK, FORWARD -> Glyphs.drawable.ic_back
    HOME -> Glyphs.drawable.ic_home
    ADDRESS, HOME_SEARCH, FIND -> Glyphs.drawable.ic_search
    TABS -> R.drawable.ic_tab_stack
    MENU -> R.drawable.ic_menu
    REFRESH -> R.drawable.ic_refresh
    STOP, CLOSE_TAB -> R.drawable.ic_close
    NEW_TAB -> R.drawable.ic_new_tab
    NEW_PRIVATE -> R.drawable.ic_private
    HISTORY -> R.drawable.ic_history
    EXTENSIONS -> R.drawable.ic_extensions
    BOOKMARKS -> R.drawable.ic_bookmark
    SAVE_BOOKMARK -> R.drawable.ic_bookmark_add
    SHARE -> R.drawable.ic_share
    SHARE_QR -> R.drawable.ic_scan
    MENU_SETTINGS -> R.drawable.ic_settings
    EDIT_MENU -> R.drawable.ic_edit
    PRINT -> R.drawable.ic_print
    OPEN_FILE -> R.drawable.ic_folder
    SITE -> R.drawable.ic_tune
    NEXT_TAB, PREVIOUS_TAB -> R.drawable.ic_tab_next
    SEARCH_SETTINGS -> R.drawable.ic_search_settings
    DOWNLOADS -> R.drawable.ic_download
    DESKTOP -> R.drawable.ic_display
    TEXT_SIZE -> R.drawable.ic_zoom_in
    VIDEOS -> R.drawable.ic_playback
    PIN_HOME -> R.drawable.ic_add_home
    PIN_DESKTOP -> R.drawable.ic_add_desktop
    DIAGNOSTICS -> R.drawable.ic_info
}

@Composable
internal fun ToolbarGlyph(command: BrowserCommand, count: Int? = null, modifier: Modifier = Modifier) {
    if (command == SHARE_QR) {
        Icon(androidx.compose.material.icons.Icons.Outlined.QrCode, null, modifier.size(24.dp))
        return
    }
    if (command == TABS && count != null) {
        TabCounter(count, modifier)
        return
    }
    // Both source arrows are auto-mirrored in RTL. Reverse only their opposite actions.
    val icon = if (command == FORWARD || command == PREVIOUS_TAB) modifier.scale(-1f, 1f) else modifier
    Icon(painterResource(command.glyph), null, icon.size(24.dp))
}

internal fun tabCountLabel(count: Int) = if (count > 99) "99+" else count.toString()

@Composable
private fun TabCounter(count: Int, modifier: Modifier) {
    val label = tabCountLabel(count)
    // Digits are part of the glyph. The parent button announces the full count.
    val height = when (label.length) {
        1 -> 12.dp
        2 -> 10.5.dp
        else -> 8.dp
    }
    Box(modifier.size(24.dp).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_tab_frame), null, Modifier.fillMaxSize())
        Text(label, maxLines = 1, softWrap = false, color = LocalContentColor.current,
            style = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold,
                fontSize = with(LocalDensity.current) { height.toSp() }, letterSpacing = 0.sp))
    }
}
