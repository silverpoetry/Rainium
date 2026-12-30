package silverpoetry.rainium.window

import silverpoetry.rainium.design.R as Glyphs
import silverpoetry.rainium.design.scrollSemantics
import androidx.compose.foundation.lazy.rememberLazyListState
import silverpoetry.rainium.design.BrowserListItem
import silverpoetry.rainium.design.BrowserMessage
import silverpoetry.rainium.design.MessageAction

import silverpoetry.rainium.design.BrowserDialog
import silverpoetry.rainium.design.CommandChoiceGroup
import silverpoetry.rainium.design.LocalMiuix
import silverpoetry.rainium.design.CommandMenuButton
import silverpoetry.rainium.design.CommandItem
import silverpoetry.rainium.design.CommandDivider
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import silverpoetry.rainium.browser.*

/** Expire the one Undo even if another sheet is covering it. Private browsing never shows it. */
@Composable
internal fun TabUndoLifetime(actions: BrowserActions, mode: BrowsingMode) {
    val group = actions.pendingUndo ?: return
    val timeout = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
        4800, containsText = true, containsControls = true) ?: 4800L
    LaunchedEffect(group.key, mode, actions.overviewMode) {
        if (mode == BrowsingMode.REGULAR && actions.overviewMode != BrowsingMode.PRIVATE) delay(timeout)
        actions.clearUndo(group.key)
    }
}

@Composable
internal fun TabUndo(actions: BrowserActions, modifier: Modifier) {
    val group = actions.pendingUndo ?: return
    BrowserMessage(modifier = modifier, action = {
        MessageAction("撤销", { actions.restoreClosed(group.key) })
    }) {
        Text(if (group.size == 1) "已关闭标签页" else "已关闭 " + group.size + " 个标签页")
    }
}

@Composable
internal fun TabCommands(
    list: Boolean, hasHistory: Boolean, canSelect: Boolean, canClose: Boolean,
    search: (() -> Unit)?, switch: () -> Unit, select: () -> Unit, recent: () -> Unit, close: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    if (search != null) IconButton(search) { Icon(painterResource(Glyphs.drawable.ic_search), "搜索标签页") }
    IconButton(switch) {
        Icon(painterResource(if (list) R.drawable.ic_grid else R.drawable.ic_list),
            if (list) "切换卡片" else "切换列表")
    }
    Box {
        CommandMenuButton(expanded, { expanded = it }, "标签页选项", icon = {
            if (LocalMiuix.current) Icon(painterResource(Glyphs.drawable.ic_more), null)
            else Icon(Icons.Outlined.MoreVert, null)
        }) {
            if (LocalMiuix.current) {
                CommandChoiceGroup("切换视图", ImageVector.vectorResource(if (list) R.drawable.ic_list else R.drawable.ic_grid),
                    listOf("卡片视图", "列表视图"), if (list) 1 else 0) { index ->
                    expanded = false
                    if ((index == 1) != list) switch()
                }
            }
            CommandItem("选择标签页", Icons.Outlined.Checklist, enabled = canSelect) { expanded = false; select() }
            if (hasHistory) CommandItem("最近关闭", Icons.Outlined.Restore) { expanded = false; recent() }
            if (canClose) {
                CommandDivider()
                CommandItem("关闭所有未固定标签", ImageVector.vectorResource(R.drawable.ic_close), destructive = true) { expanded = false; close() }
            }
        }
    }
}

@Composable
internal fun TabBatchConfirmation(count: Int, privateMode: Boolean, cancel: () -> Unit, confirm: () -> Unit) {
    BrowserDialog(
        onDismissRequest = cancel,
        icon = { Icon(painterResource(if (privateMode) R.drawable.ic_private_view else R.drawable.ic_tab_stack), null) },
        title = { Text("关闭 " + count + " 个" + (if (privateMode) "无痕标签页？" else "标签页？")) },
        text = { Text(if (privateMode) "关闭后无法恢复无痕标签。" else "未提交的表单内容可能丢失。") },
        confirmButton = { Action(confirm, destructive = true) { Text("关闭标签页") } },
        dismissButton = { Action(cancel) { Text("取消") } },
    )
}

@Composable
internal fun RecentTabRows(groups: List<ClosedGroup>, onRestore: (Long) -> Unit, padding: PaddingValues = PaddingValues()) {
    val itemsState = rememberLazyListState()
    androidx.compose.foundation.lazy.LazyColumn(modifier = Modifier.fillMaxSize().scrollSemantics(itemsState),
        state = itemsState, contentPadding = padding) {
        items(groups.size, key = { groups[it].key }) { index ->
            val group = groups[index]
            Surface(onClick = { onRestore(group.key) }) {
                BrowserListItem(
                    headlineContent = {
                        Text(group.title.ifBlank { "已关闭的网页" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    supportingContent = if (group.size == 1) null else {
                        { Text("恢复 " + group.size + " 个标签页") }
                    },
                    leadingContent = { Icon(painterResource(if (group.size > 1) R.drawable.ic_tab_stack else R.drawable.ic_history), null) },
                    trailingContent = { Icon(Icons.Outlined.Restore, "重新打开") },
                )
            }
        }
    }
}
