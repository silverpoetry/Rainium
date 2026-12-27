package silverpoetry.rainium.window

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.BrowserCommand
import silverpoetry.rainium.browser.ExtensionShortcut
import silverpoetry.rainium.browser.Toolbar

@Composable
internal fun ExtensionIcon(actions: BrowserActions, item: ExtensionShortcut, size: Dp = 24.dp) {
    val icon = remember(actions, item) { actions.icon(item)?.asImageBitmap() }
    if (icon == null) ToolbarGlyph(BrowserCommand.EXTENSIONS)
    else Image(icon, null, Modifier.size(size))
}
