package silverpoetry.rainium.window

import silverpoetry.rainium.design.FeedbackSurface
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import silverpoetry.rainium.design.CommandMenu
import silverpoetry.rainium.design.LocalMiuix
import silverpoetry.rainium.design.browserHorizontalScroll
import silverpoetry.rainium.design.browserVerticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import silverpoetry.rainium.design.CommandDivider
import silverpoetry.rainium.design.CommandItem
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import silverpoetry.rainium.browser.WebSelection
import silverpoetry.rainium.browser.WebSelection.Action

/** In-window controls retain the renderer's focus, including on vendor ROMs and nested displays. */
@Composable
internal fun SelectionBar(
    selection: WebSelection,
    canShare: Boolean,
    search: (String) -> Unit,
    open: (String) -> Unit,
    share: (String) -> Unit,
) {
    val contextMenu = Action.COPY_LINK in selection.actions || Action.SAVE_IMAGE in selection.actions
    BackHandler { selection.dismiss() }
    // A new panel, tab or web prompt can remove this composable without a
    // click. End the native menu too. The generation check protects a new press.
    DisposableEffect(selection) {
        onDispose { selection.dismiss() }
    }
    if (contextMenu && LocalMiuix.current) {
        key(selection) {
            // The controls host centres its children. Anchor to the physical
            // viewport origin instead, even in RTL or close to a clipped edge.
            Box(Modifier.layout { measurable, constraints ->
                val anchor = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(1, 1))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    anchor.place(selection.centerX.coerceIn(0, (constraints.maxWidth - 1).coerceAtLeast(0)),
                        selection.bottom.coerceIn(0, (constraints.maxHeight - 1).coerceAtLeast(0)))
                }
            }) {
                CommandMenu(true, selection::dismiss) {
                    LinkCommands(selection, canShare, search, open, share)
                }
            }
        }
        return
    }
    val placement = Modifier.zIndex(1f).layout { measurable, constraints ->
        val gap = 8.dp.roundToPx()
        val panel = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0,
            maxWidth = (constraints.maxWidth - 2 * gap).coerceAtLeast(0)))
        val above = selection.top - panel.height - gap
        val top = if (above >= gap) above else selection.bottom + 2 * gap
        layout(constraints.maxWidth, constraints.maxHeight) {
            val x = (selection.centerX - panel.width / 2)
                .coerceIn(gap, (constraints.maxWidth - panel.width - gap).coerceAtLeast(gap))
            val y = top.coerceIn(0, (constraints.maxHeight - panel.height - gap).coerceAtLeast(0))
            panel.place(x, y)
        }
    }
    val commands = @Composable {
        if (contextMenu) {
            Column(Modifier.width(232.dp).browserVerticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
                LinkCommands(selection, canShare, search, open, share)
            }
        } else {
            Row(Modifier.browserHorizontalScroll(rememberScrollState()).padding(horizontal = 6.dp)) {
                for (action in selection.actions) {
                    if (action == Action.SHARE && !canShare) continue
                    TextButton(onClick = { selection.perform(action, search) }) {
                        Text(action.label, maxLines = 1,
                            color = if (LocalMiuix.current) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
    if (LocalMiuix.current) {
        FeedbackSurface(placement, commands)
    } else {
        Surface(placement, shape = if (contextMenu) MaterialTheme.shapes.extraLarge else CircleShape,
            shadowElevation = 6.dp, color = MaterialTheme.colorScheme.surfaceContainerHigh, content = commands)
    }
}

private val Action.label: String get() = when (this) {
    Action.COPY -> "复制"
    Action.LINK_OPTIONS -> "链接"
    Action.COPY_LINK -> "复制链接"
    Action.COPY_IMAGE_LINK -> "复制图片地址"
    Action.OPEN_LINK -> "在新标签页中打开"
    Action.SAVE_LINK -> "下载链接文件"
    Action.SHARE_LINK -> "分享链接"
    Action.SAVE_IMAGE -> "保存图片"
    Action.CUT -> "剪切"
    Action.PASTE -> "粘贴"
    Action.PASTE_PLAIN -> "粘贴为纯文本"
    Action.SHARE -> "分享"
    Action.ALL -> "全选"
    Action.SEARCH -> "搜索"
}

@Composable
private fun LinkCommands(selection: WebSelection, canShare: Boolean, search: (String) -> Unit,
    open: (String) -> Unit, share: (String) -> Unit) {
    for (action in selection.actions) {
        if (action == Action.SHARE_LINK && !canShare) continue
        if (action == Action.OPEN_LINK && Action.SAVE_IMAGE in selection.actions)
            CommandDivider()
        val icon = when (action) {
            Action.OPEN_LINK -> ImageVector.vectorResource(R.drawable.ic_new_tab)
            Action.COPY_LINK -> Icons.Outlined.Link
            Action.SHARE_LINK -> ImageVector.vectorResource(R.drawable.ic_share)
            Action.SAVE_LINK -> ImageVector.vectorResource(R.drawable.ic_download)
            Action.COPY_IMAGE_LINK -> Icons.Outlined.ContentCopy
            Action.SAVE_IMAGE -> Icons.Outlined.Image
            else -> continue
        }
        CommandItem(action.label, icon,
            onClick = {
                selection.perform(action, when (action) {
                    Action.OPEN_LINK -> open
                    Action.SHARE_LINK -> share
                    else -> search
                })
            },
        )
    }
}
