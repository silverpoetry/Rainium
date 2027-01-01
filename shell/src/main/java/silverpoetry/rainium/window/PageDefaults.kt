package silverpoetry.rainium.window

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.PageReading
import silverpoetry.rainium.browser.StartPage
import silverpoetry.rainium.design.*

@Composable
internal fun PageDefaults(actions: BrowserActions) {
    val options = actions.options
    val current = options.startPage
    val custom = current.takeUnless { it.isEmpty() || it == StartPage.BLANK }
    var choose by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf(false) }
    SettingLink("起始页", when (current) {
        "" -> "Rainium 主页"
        StartPage.BLANK -> "空白页"
        else -> "指定网址"
    }, R.drawable.ic_page) { choose = true }
    if (choose) BrowserChoiceSheet("起始页", { choose = false },
        "用于启动浏览器、打开普通新标签和点按主页。无痕标签不会访问指定网址。") { finish ->
        DialogChoice("Rainium 主页", current.isEmpty()) { finish { choose = false; options.chooseStartPage("") } }
        DialogChoice("空白页", current == StartPage.BLANK) { finish { choose = false; options.chooseStartPage(StartPage.BLANK) } }
        DialogChoice("指定网址", custom != null, custom?.let { silverpoetry.rainium.address.WebAddress.parse(it)?.authority }) {
            finish { choose = false; edit = true }
        }
    }
    if (edit) {
        var input by remember { mutableStateOf(custom.orEmpty()) }
        val url = remember(input) { StartPage.address(input) }
        val active = remember { actions.startCandidate() }
        BrowserDialog({ edit = false }, title = { Text("指定网址") }, text = {
            Column {
                BrowserField(input, { input = it.take(8192) }, Modifier.fillMaxWidth(), label = "网址",
                    isError = input.isNotEmpty() && url == null, maxLines = 3,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false))
                if (active.isNotEmpty()) TextButton({ input = active }) { Text("使用当前网页") }
                if (url == null && input.isNotEmpty()) Text("请输入有效的 HTTP 或 HTTPS 网址",
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }, confirmButton = {
            Action({ url?.let(options::chooseStartPage); edit = false }, enabled = url != null, prominent = true) {
                Text("保存")
            }
        }, dismissButton = { Action({ edit = false }) { Text("取消") } })
    }
}

@Composable
internal fun ZoomControl(initial: Int, reset: Int, label: String, apply: (Int) -> Boolean) {
    var saved by remember(initial) { mutableIntStateOf(initial) }
    var percent by remember(initial) { mutableIntStateOf(initial) }
    var failed by remember { mutableStateOf(false) }
    fun scale(value: Int) {
        val bounded = value.coerceIn(PageReading.MIN_ZOOM, PageReading.MAX_ZOOM)
        failed = !apply(bounded)
        if (!failed) saved = bounded
        percent = saved
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ scale(percent - 10) }, enabled = percent > PageReading.MIN_ZOOM) { Icon(Icons.Outlined.Remove, "缩小") }
        PreferenceSlider(percent.toFloat(), { percent = it.toInt() }, modifier = Modifier.weight(1f),
            range = PageReading.MIN_ZOOM.toFloat()..PageReading.MAX_ZOOM.toFloat(), steps = 15,
            onValueChangeFinished = { scale(percent) })
        IconButton({ scale(percent + 10) }, enabled = percent < PageReading.MAX_ZOOM) { Icon(Icons.Outlined.Add, "放大") }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$label  $percent%", Modifier.weight(1f))
        TextButton({ scale(reset) }, enabled = percent != reset) { Text("恢复默认") }
    }
    if (failed) Text("缩放未生效，请重新打开网页", color = MaterialTheme.colorScheme.error)
}
