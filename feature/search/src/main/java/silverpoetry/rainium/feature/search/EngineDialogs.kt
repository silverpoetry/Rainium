package silverpoetry.rainium.feature.search

import silverpoetry.rainium.design.browserVerticalScroll
import silverpoetry.rainium.design.panelVerticalScroll
import silverpoetry.rainium.design.rememberDialogClose
import silverpoetry.rainium.design.BrowserRadioButton
import silverpoetry.rainium.design.BrowserField
import silverpoetry.rainium.design.BrowserDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.search.*

@Composable
fun ChooseEngine(catalog: SearchCatalog, scope: SearchScope, close: () -> Unit, save: (SearchCatalog) -> Unit) {
    val home = scope == SearchScope.HOME
    val selected = if (home) catalog.home else catalog.global
    BrowserDialog(onDismissRequest = close, title = { Text(if (home) "主页搜索引擎" else "默认搜索引擎") },
        bodyScrolls = true, text = {
            Column(Modifier.panelVerticalScroll(rememberScrollState())) {
                val choices = if (home) listOf(null) + catalog.engines else catalog.engines
                choices.forEach { engine ->
                    val checked = engine?.id == selected
                    val choose = rememberDialogClose { save(catalog.select(scope, engine?.id)) }
                    Row(Modifier.fillMaxWidth().selectable(checked, role = Role.RadioButton, onClick = choose)
                        .heightIn(min = 58.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (engine != null) Badge(engine)
                        Text(engine?.name ?: "跟随默认", Modifier.weight(1f).padding(horizontal = 10.dp))
                        BrowserRadioButton(checked, null)
                    }
                }
            }
        })
}

@Composable
internal fun EditEngine(catalog: SearchCatalog, item: Engine?, close: () -> Unit, save: (SearchCatalog) -> Unit) {
    var name by rememberSaveable { mutableStateOf(item?.name.orEmpty()) }
    var url by rememberSaveable { mutableStateOf(item?.template.orEmpty()) }
    val others = catalog.engines.filterNot { it.id == item?.id }
    val nameError = when {
        !Engine.validName(name.trim()) -> "请输入 1 至 48 个字符"
        others.any { it.name.lowercase() == name.trim().lowercase() } -> "名称已存在"
        else -> null
    }
    val urlError = when {
        !Engine.validTemplate(url.trim()) -> "请输入完整网址，用 %s 代替搜索词"
        others.any { it.template == url.trim() } -> "搜索地址已存在"
        else -> null
    }
    BrowserDialog(onDismissRequest = close, title = { Text(if (item == null) "添加搜索引擎" else "编辑搜索引擎") },
        bodyScrolls = true, text = {
            Column(Modifier.browserVerticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BrowserField(name, { name = it }, Modifier.fillMaxWidth(), label = "名称", singleLine = true,
                    isError = name.isNotEmpty() && nameError != null,
                    supportingText = { if (name.isNotEmpty() && nameError != null) Text(nameError) })
                BrowserField(url, { url = it }, Modifier.fillMaxWidth(), label = "搜索地址", minLines = 2, maxLines = 4,
                    isError = url.isNotEmpty() && urlError != null,
                    supportingText = { Text(if (url.isNotEmpty() && urlError != null) urlError else "例如 https://example.org/search?q=%s") })
                if (urlError == null) {
                    Text("搜索地址预览", style = MaterialTheme.typography.labelLarge)
                    Text(Engine.expand(url.trim(), "雨 +&%"), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Action(onClick = { save(catalog.put(item?.id, name, url)) }, enabled = nameError == null && urlError == null, prominent = true) { Text("保存")
            }
        }, dismissButton = { Action(onClick = close) { Text("取消") } })
}
