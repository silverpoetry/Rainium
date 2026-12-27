package silverpoetry.rainium.design

import androidx.compose.foundation.layout.*
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassDialog

/** Route back, drag, outside tap and the panel's own collapse control through
 * one close animation. Only release the editor's draft after the animation. */
@Composable
fun MiuixPanel(
    title: String, enabled: Boolean, limit: Dp, dismissed: () -> Unit,
    wideWidth: Dp? = null,
    content: @Composable (close: () -> Unit) -> Unit,
) {
    var open by remember { mutableStateOf(true) }
    val finish by rememberUpdatedState(dismissed)
    fun close() { if (enabled) open = false }
    val backdrop = overlayBackdrop()
    val panel = @Composable {
        Column(Modifier.fillMaxWidth().heightIn(max = limit).semantics { paneTitle = title }) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                PanelBackdrop { content(::close) }
            }
        }
    }
    GuardOverlayExit(!open || !enabled)
    val complete = { if (!open) finish() }
    if (wideWidth != null) {
        GlassDialog(
            show = open, onDismissRequest = ::close, onDismissFinished = complete,
            backdrop = backdrop, largeScreen = true,
            maxWidth = wideWidth, insideMargin = DpSize(0.dp, 12.dp),
            containerColor = modalSurfaceColor(), content = panel,
        )
    } else {
        GlassBottomSheet(
            show = open, allowDismiss = enabled, onDismissRequest = ::close, onDismissFinished = complete,
            backdrop = backdrop, sheetMaxWidth = 540.dp,
            insideMargin = DpSize.Zero, containerColor = modalSurfaceColor(),
        ) { panel() }
    }
}
