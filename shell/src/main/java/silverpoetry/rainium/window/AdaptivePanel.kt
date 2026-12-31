package silverpoetry.rainium.window

import silverpoetry.rainium.design.BrowserPanelFrame
import silverpoetry.rainium.design.BrowserSearchField
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import silverpoetry.rainium.design.LocalMiuix
import silverpoetry.rainium.design.MiuixPanel
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss as dismissAction
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

internal val LocalPanelClose = compositionLocalOf<(() -> Unit)?> { null }

/** Use the current style’s action panel at the available window size. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AdaptivePanel(title: String, dismiss: () -> Unit, collection: Boolean = false,
    gestures: Boolean = true, wideWidth: androidx.compose.ui.unit.Dp = 412.dp, handleHeader: Boolean = false,
    content: @Composable ColumnScope.() -> Unit) {
    val panelContent: @Composable (() -> Unit, Modifier) -> Unit = { close, modifier ->
        CompositionLocalProvider(LocalPanelClose provides close) {
            if (handleHeader) {
                BrowserPanelFrame(title = { Text(title) }, modifier = modifier) {
                    Column(Modifier.fillMaxWidth(), content = content)
                }
            } else Column(modifier.fillMaxWidth(), content = content)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 640.dp && maxHeight >= 480.dp
        val width = if (collection) (maxWidth * .46f).coerceIn(420.dp, 560.dp) else wideWidth
        if (!wide || handleHeader || LocalMiuix.current) {
            val density = LocalDensity.current
            val top = with(density) { WindowInsets.safeDrawing.getTop(this).toDp() }
            val height = (maxHeight - top - 16.dp).coerceAtLeast(0.dp)
            if (LocalMiuix.current) {
                MiuixPanel(title, gestures, (height - 46.dp).coerceAtLeast(0.dp), dismiss,
                    wideWidth = width.takeIf { wide && !handleHeader }) { close ->
                    panelContent(close, Modifier)
                }
                return@BoxWithConstraints
            }
            val canDismiss = rememberUpdatedState(gestures)
            val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true,
                confirmValueChange = { it != SheetValue.Hidden || canDismiss.value })
            val handleHeight = if (handleHeader) 24.dp else 40.dp
            val colors = MaterialTheme.colorScheme
            val scope = rememberCoroutineScope()
            fun hide() {
                if (gestures) scope.launch {
                    sheet.hide()
                    if (!sheet.isVisible) dismiss()
                }
            }
            ModalBottomSheet(onDismissRequest = dismiss, sheetGesturesEnabled = gestures,
                modifier = Modifier.semantics { paneTitle = title },
                sheetMaxWidth = maxWidth.coerceAtMost(560.dp), sheetState = sheet,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                dragHandle = null, containerColor = if (handleHeader) colors.surfaceContainerHigh else colors.surfaceContainerLow) {
                // Keep the handle's focus and ripple inside the handle rather than
                // allowing the sheet to add an unbounded clickable wrapper.
                Box(Modifier.align(Alignment.CenterHorizontally).size(64.dp, handleHeight)
                    .clip(RoundedCornerShape(percent = 50)).clickable(enabled = gestures, onClick = ::hide)
                    .semantics {
                        contentDescription = "收起$title"
                        if (gestures) dismissAction { hide(); true }
                    }, contentAlignment = Alignment.Center) {
                    Spacer(Modifier.size(32.dp, 4.dp)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .46f),
                            RoundedCornerShape(2.dp)))
                }
                panelContent(::hide, Modifier.heightIn(max = (height - handleHeight).coerceAtLeast(0.dp)))
            }
        } else {
            Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                Box(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), contentAlignment = Alignment.TopEnd) {
                    Box(Modifier.matchParentSize().clickable(interactionSource = null, indication = null,
                        enabled = gestures, onClickLabel = "关闭$title", onClick = dismiss))
                    Surface(Modifier.width(width).then(if (collection) Modifier.fillMaxHeight() else Modifier)
                        .semantics { paneTitle = title }, shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Column(Modifier.padding(vertical = 12.dp), content = content)
                    }
                }
            }
        }
    }
}


@Composable
internal fun LibrarySearch(query: String, placeholder: String, modifier: Modifier = Modifier,
    requestEditing: Boolean = false, change: (String) -> Unit) {
    BrowserSearchField(query, { change(it.take(256)) }, placeholder, modifier, requestEditing = requestEditing)
}
