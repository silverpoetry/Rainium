package silverpoetry.rainium.window

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import silverpoetry.rainium.browser.PrivateExtension
import silverpoetry.rainium.browser.PrivateExtension.Access

/** Private tabs can read selected regular collections, never write back a visit. */
@Composable
internal fun PrivateSettings(actions: BrowserActions) {
    SettingsGroup("在无痕模式下显示") { SettingsSwitches(SettingPage.DATA, actions.options) }
    PrivateHint("仅查看已有内容。打开网站时仍使用无痕标签，不保存浏览和搜索历史。")
    var rows by remember(actions) { mutableStateOf<List<PrivateExtension>?>(null) }
    var revision by remember(actions) { mutableIntStateOf(0) }
    var failed by remember(actions) { mutableStateOf(false) }
    // Chromium reloads an enabled extension after a change. Do not lose the row
    // while the registry is between its unload and load notifications.
    LaunchedEffect(actions, revision) {
        if (revision > 0) delay(300)
        rows = actions.privateExtensions()
        if (rows.isNullOrEmpty() || revision > 0) {
            delay(900)
            rows = actions.privateExtensions()
        }
    }
    SettingsGroup("允许在无痕模式下运行的扩展") {
        val installed = rows
        if (installed.isNullOrEmpty()) Text(if (installed == null) "正在读取扩展…" else "暂无已安装的扩展",
            Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
        else for (item in installed) key(item.id) {
            val note = when (item.status) {
                Access.UNSUPPORTED -> "此扩展不支持无痕模式"
                Access.DISABLED, Access.DISABLED_ALLOWED -> "扩展已停用"
                else -> null
            }
            SettingsToggle(item.name, note, item.allowed, enabled = item.canChange) { value ->
                failed = !actions.setPrivateAccess(item, value)
                if (!failed) rows = rows?.map {
                    if (it.id != item.id) it else item.copy(status = when {
                        value -> Access.ALLOWED
                        item.status == Access.DISABLED_ALLOWED -> Access.DISABLED
                        else -> Access.BLOCKED
                    })
                }
                revision++
            }
        }
    }
    if (failed) Text("未能更改权限，请重试。", Modifier.padding(horizontal = 12.dp),
        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    PrivateHint("新安装的扩展默认关闭。允许后，扩展可能读取和保存无痕网页内容。更改后请刷新已打开的网页。")
}

@Composable
private fun PrivateHint(message: String) {
    Text(message, Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}
