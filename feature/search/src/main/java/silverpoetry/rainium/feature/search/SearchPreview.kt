package silverpoetry.rainium.feature.search

import silverpoetry.rainium.design.browserHorizontalScroll
import silverpoetry.rainium.design.browserVerticalScroll
import silverpoetry.rainium.design.CategoryChip
import silverpoetry.rainium.design.BrowserField
import silverpoetry.rainium.design.BrowserDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.search.*

/** Local navigation preview. Input is transient and never stored in saved instance state. */
@Composable
internal fun SearchPreview(catalog: SearchCatalog, close: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var source by rememberSaveable { mutableStateOf(InputSource.ADDRESS_BAR) }
    val keyboard = LocalSoftwareKeyboardController.current
    val target = remember(text, source, catalog) { SearchResolver.resolve(text, source, catalog) }
    BrowserDialog(
        onDismissRequest = close,
        title = { Text("搜索预览") },
        bodyScrolls = true, text = {
            Column(Modifier.fillMaxWidth().browserVerticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.browserHorizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (entry in InputSource.entries) {
                        CategoryChip(when (entry) {
                            InputSource.ADDRESS_BAR -> "地址栏"
                            InputSource.HOME -> "主页"
                            InputSource.POPUP -> "弹出搜索"
                        }, entry == source) { source = entry }
                    }
                }
                BrowserField(text, { text = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = "关键词或网址",
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, autoCorrectEnabled = false),
                    keyboardActions = KeyboardActions(onDone = { keyboard?.hide() }))
                when (target) {
                    Destination.Error.EMPTY -> Text("当前使用" + " " + catalog.selected(source.scope).name)
                    Destination.Error.INVALID_ADDRESS -> Text("请检查网址或端口", color = MaterialTheme.colorScheme.error)
                    Destination.Error.TOO_LONG -> Text("输入过长", color = MaterialTheme.colorScheme.error)
                    Destination.Error.UNAVAILABLE_ENGINE -> Text("搜索引擎已移除")
                    is Destination.Web -> ResultAddress("直接访问", target.url)
                    is Destination.Query -> ResultAddress(target.engine.name + " 搜索", target.url)
                }
                Text("仅预览，不访问网站", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { Action(onClick = close) { Text("关闭") } },
    )
}

@Composable
private fun ResultAddress(label: String, url: String) {
    Text(label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    SelectionContainer {
        Text(url, style = MaterialTheme.typography.bodyMedium)
    }
}
