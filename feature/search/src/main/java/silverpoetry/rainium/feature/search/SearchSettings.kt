package silverpoetry.rainium.feature.search

import silverpoetry.rainium.design.browserVerticalScroll
import silverpoetry.rainium.design.BrowserProgress
import silverpoetry.rainium.design.LocalMiuix
import silverpoetry.rainium.design.MiuixLink
import silverpoetry.rainium.design.MiuixToggle
import silverpoetry.rainium.design.PreferenceScaffold

import silverpoetry.rainium.design.BrowserDialog
import silverpoetry.rainium.design.ReorderMotion
import silverpoetry.rainium.design.rememberReorderMotion
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import silverpoetry.rainium.design.R
import silverpoetry.rainium.design.SettingDivider
import silverpoetry.rainium.design.SettingGroup
import silverpoetry.rainium.search.*

@Composable
fun SearchSettings(model: SearchModel, back: () -> Unit, active: Boolean = true) {
    val state by model.state.collectAsStateWithLifecycle()
    var preview by rememberSaveable { mutableStateOf(false) }
    val resolver = LocalContext.current.applicationContext.contentResolver
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val id = pending
        pending = null
        if (id != null && uri?.scheme == "content") {
            model.changeIcon(id) { resolver.openInputStream(uri) }
        }
    }
    val motion = rememberReorderMotion(state.catalog?.engines?.size ?: 0, state.catalog)
    val leave = { motion.settleNow(); back() }
    BackHandler(enabled = active, onBack = leave)
    val colors = MaterialTheme.colorScheme
    Scaffold(containerColor = colors.surfaceContainerLow, contentWindowInsets = WindowInsets(0)) { insets ->
        val previewAction: @Composable () -> Unit = {
            TextButton(onClick = { motion.settleNow(); preview = true }, enabled = state.catalog != null) { Text("预览") }
        }
        PreferenceScaffold(
            title = "搜索设置", modifier = Modifier.padding(insets).widthIn(max = 1080.dp),
            navigation = { IconButton(onClick = leave) { Icon(painterResource(R.drawable.ic_back), "返回") } },
            actions = previewAction, materialBar = {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalIconButton(onClick = leave, colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = colors.surfaceContainerLowest, contentColor = colors.onSurface)) {
                        Icon(painterResource(R.drawable.ic_back), "返回")
                    }
                    Text("搜索设置", Modifier.padding(start = 12.dp).weight(1f), style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold)
                    previewAction()
                }
            },
        ) {
            state.error?.let { message ->
                Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(message,
                        Modifier.weight(1f), color = colors.error)
                    TextButton(onClick = model::load) { Text("重新读取") }
                }
            }
            val catalog = state.catalog
            if (catalog == null) {
                if (state.busy) BrowserProgress(Modifier.fillMaxWidth())
            } else {
                CompositionLocalProvider(LocalIcons provides state.icons) {
                    CatalogContent(catalog, motion, model::save) { id, clear ->
                        if (clear) model.changeIcon(id, null)
                        else {
                            pending = id
                            picker.launch("image/*")
                        }
                    }
                }
                if (preview) SearchPreview(catalog) { preview = false }
            }
        }
    }
}

@Composable
private fun CatalogContent(catalog: SearchCatalog, motion: ReorderMotion, save: (SearchCatalog) -> Unit, icon: (String, Boolean) -> Unit) {
    var dialog by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val open: (String, String?) -> Unit = { mode, id ->
        if (mode == "pick" || mode == "clear") icon(requireNotNull(id), mode == "clear")
        else {
            selected = id
            dialog = mode
        }
    }
    val close = { dialog = "" }
    val apply: (SearchCatalog) -> Unit = { save(it); close() }
    val choices: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
            SettingGroup("搜索引擎") {
                Option(R.drawable.ic_search, "默认搜索引擎", catalog.selected(SearchScope.GLOBAL).name) {
                    open("global", null)
                }
                SettingDivider()
                Option(R.drawable.ic_home, "主页搜索引擎",
                    if (catalog.home == null) "跟随默认" else catalog.selected(SearchScope.HOME).name) {
                    open("home", null)
                }
            }
            if (LocalContext.current.applicationContext is SuggestionSource) SettingGroup("搜索建议") {
                val description = "开启后，普通标签页输入的关键词会发给百度。无痕模式不使用。"
                val toggle = { value: Boolean -> save(catalog.copy(onlineSuggestions = value)) }
                if (LocalMiuix.current) MiuixToggle("百度搜索联想", description, catalog.onlineSuggestions, true, toggle)
                else Row(Modifier.fillMaxWidth().toggleable(catalog.onlineSuggestions, role = Role.Switch, onValueChange = toggle)
                    .padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Symbol(R.drawable.ic_bulb)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text("百度搜索联想", style = MaterialTheme.typography.titleMedium)
                        Text(description, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(catalog.onlineSuggestions, onCheckedChange = null)
                }
            }
        }
    }
    val engineScroll = rememberScrollState()
    var viewport by remember { mutableStateOf(0f..0f) }
    val engines: @Composable () -> Unit = {
        SettingGroup("管理搜索引擎") {
            EngineList(catalog, save, open, engineScroll, viewport, motion)
            TextButton(onClick = { open("edit", null) }, modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
                enabled = catalog.engines.size < 128) {
                Icon(painterResource(R.drawable.ic_add), null)
                Spacer(Modifier.width(6.dp))
                Text("添加搜索引擎")
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned {
        val top = it.positionInWindow().y
        viewport = top..top + it.size.height
    }) {
        val gutter = if (LocalMiuix.current) 12.dp else 20.dp
        val pane = Modifier.browserVerticalScroll(rememberScrollState()).padding(horizontal = gutter, vertical = 12.dp)
        if (maxWidth >= 740.dp) {
            Row {
                Column(Modifier.weight(1f).then(pane)) { choices() }
                Column(Modifier.weight(1f).browserVerticalScroll(engineScroll).padding(gutter, 12.dp)) { engines() }
            }
        } else {
            Column(Modifier.browserVerticalScroll(engineScroll).padding(gutter, 12.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) { choices(); engines() }
        }
    }
    val item = catalog.engines.find { it.id == selected }
    when (dialog) {
        "global", "home" -> ChooseEngine(catalog, if (dialog == "home") SearchScope.HOME else SearchScope.GLOBAL, close, apply)
        "edit" -> EditEngine(catalog, item, close, apply)
        "delete" -> if (item != null) BrowserDialog(
            onDismissRequest = close, title = { Text("删除“" + item.name + "”？") },
            text = { Text("已保存的书签和历史记录会保留。") },
            confirmButton = { Action(onClick = { apply(catalog.remove(item.id)) }, destructive = true) { Text("删除")
            } }, dismissButton = { Action(onClick = close) { Text("取消") } },
        )
    }
}

@Composable
private fun Option(icon: Int, title: String, value: String, onClick: () -> Unit) {
    if (LocalMiuix.current) {
        MiuixLink(title, value, action = onClick)
        return
    }
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Symbol(icon)
        if (LocalDensity.current.fontScale > 1.15f || value.length > 9) {
            Column(Modifier.padding(horizontal = 12.dp).weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            Text(title, Modifier.padding(start = 12.dp).weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(value, Modifier.widthIn(max = 104.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        Icon(painterResource(R.drawable.ic_arrow), null, Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.outline)
    }
}

@Composable
internal fun Symbol(icon: Int) {
    Box(Modifier.size(38.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
        contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}
