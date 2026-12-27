package silverpoetry.rainium.window

import silverpoetry.rainium.design.browserHorizontalScroll
import silverpoetry.rainium.design.browserVerticalScroll
import silverpoetry.rainium.design.LocalMiuix
import silverpoetry.rainium.design.CategoryChip
import silverpoetry.rainium.design.BrowserField
import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.design.BrowserDialog
import silverpoetry.rainium.platform.ShortcutPicture
import java.io.IOException

@Composable
internal fun SiteEditor(
    draft: HomeLayout, index: Int?, apply: (HomeLayout, ShortcutPicture?) -> Unit,
    cancel: () -> Unit, pending: ShortcutPicture? = null, defaultFolder: String? = null,
) {
    val site = index?.let { draft.sites[it] }
    var name by remember(site) { mutableStateOf(site?.name.orEmpty()) }
    var folder by remember(site, defaultFolder) { mutableStateOf(site?.folder ?: defaultFolder.orEmpty()) }
    var url by remember(site) { mutableStateOf(site?.url.orEmpty()) }
    var icon by remember(site) { mutableStateOf(site?.icon ?: ShortcutIcon.Automatic) }
    var picture by remember(site) { mutableStateOf(pending) }
    var error by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val destination = remember(url) { HomeSite.parse("", url) }
    val title = name.trim().ifEmpty { destination?.host ?: "网站" }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !loading) {
            loading = true
            error = ""
            scope.launch {
                try {
                    val photo = withContext(Dispatchers.IO) { ShortcutPicture.pick(context.contentResolver, uri) }
                    picture = photo
                    icon = photo.icon
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: IOException) {
                    error = "图片无法读取，请换一张"
                } catch (_: SecurityException) {
                    error = "无法访问所选图片"
                } catch (_: IllegalArgumentException) {
                    error = "请选择有效的图片"
                } finally {
                    loading = false
                }
            }
        }
    }

    BrowserDialog(onDismissRequest = cancel, title = { Text(if (site == null) "添加网站" else "编辑网站") },
        bodyScrolls = true, text = {
            Column(Modifier.browserVerticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    ShortcutFace(title, destination?.url, icon, 52.dp, picture, 1.dp)
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2,
                            overflow = TextOverflow.Ellipsis)
                        Text(if (loading) "正在读取图片" else when (icon) {
                            ShortcutIcon.Automatic -> "自动使用网站图标"
                            is ShortcutIcon.Letter -> "使用名称首字"
                            is ShortcutIcon.Picture -> "使用本地图片"
                        }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                val labels = listOf("自动", "文字", if (icon is ShortcutIcon.Picture) "换图" else "图片")
                val selected = when (icon) {
                    ShortcutIcon.Automatic -> 0
                    is ShortcutIcon.Letter -> 1
                    is ShortcutIcon.Picture -> 2
                }
                fun choose(index: Int) {
                    when (index) {
                        0 -> { icon = ShortcutIcon.Automatic; error = "" }
                        1 -> {
                            if (icon !is ShortcutIcon.Letter) icon = ShortcutIcon.Letter(ShortcutTone.BLUE)
                            error = ""
                        }
                        2 -> try { picker.launch(arrayOf("image/*")) }
                            catch (_: ActivityNotFoundException) { error = "没有可用的图片选择器" }
                            catch (_: SecurityException) { error = "无法打开图片选择器" }
                    }
                }
                if (LocalMiuix.current) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    labels.forEachIndexed { index, label ->
                        CategoryChip(label, index == selected, enabled = !loading, modifier = Modifier.weight(1f)) { choose(index) }
                    }
                } else SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    labels.forEachIndexed { index, label ->
                        SegmentedButton(selected = index == selected, onClick = { choose(index) },
                            shape = SegmentedButtonDefaults.itemShape(index, labels.size), enabled = !loading) { Text(label) }
                    }
                }
                (icon as? ShortcutIcon.Letter)?.let { letter ->
                    LetterPalette(letter.tone) { icon = ShortcutIcon.Letter(it) }
                }
                BrowserField(url, { url = it; error = "" }, Modifier.fillMaxWidth(), singleLine = true,
                    shape = MaterialTheme.shapes.medium, label = "网址", placeholder = "example.com",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false))
                BrowserField(name, { name = it.limited(40); error = "" }, Modifier.fillMaxWidth(), singleLine = true,
                    shape = MaterialTheme.shapes.medium, label = "名称（选填）", placeholder = "默认使用网站域名")
                BrowserField(folder, { folder = it.limited(24) }, Modifier.fillMaxWidth(), singleLine = true,
                    shape = MaterialTheme.shapes.medium, label = "文件夹（选填）", placeholder = "填写相同名称即可归组")
                val folders = remember(draft) { draft.sites.map { it.folder }.filter { it.isNotEmpty() }.distinct() }
                if (folders.isNotEmpty()) Row(Modifier.browserHorizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (label in folders) CategoryChip(label, label == folder) { folder = if (folder == label) "" else label }
                }
                if (index != null) TextButton(onClick = { apply(draft.removeSite(index), null) }, enabled = !loading) {
                    Text("移除网站", color = MaterialTheme.colorScheme.error)
                }
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        }, dismissButton = { Action(onClick = cancel) { Text("取消") } },
        confirmButton = {
            Action(enabled = url.isNotBlank() && !loading, onClick = {
                val parsed = HomeSite.parse(name, url)
                if (parsed == null) error = "请输入有效的网址"
                else {
                    val updated = draft.putSite(index, parsed.copy(folder = folder.trim(), icon = icon))
                    if (updated != null) apply(updated, picture?.takeIf { it.icon == icon })
                    else error = if (index == null && draft.sites.size >= HomeLayout.MAX_SITES)
                        "主页最多添加 " + HomeLayout.MAX_SITES + " 个网站" else "已添加该网址"
                }
            }, prominent = true) { Text("完成") }
        })
}

private fun String.limited(max: Int) = filterNot(Char::isISOControl).take(max).trimEnd { it.isHighSurrogate() }

@Composable
private fun LetterPalette(selected: ShortcutTone, change: (ShortcutTone) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup().browserHorizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.SpaceEvenly) {
        ShortcutTone.entries.forEach { tone ->
            val colors = tone.palette()
            val active = tone == selected
            Box(Modifier.size(48.dp).clip(CircleShape).selectable(active, role = Role.RadioButton, onClick = { change(tone) })
                .semantics { contentDescription = colors.name }, contentAlignment = Alignment.Center) {
                val border = if (active) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier
                Box(Modifier.size(38.dp).then(border).padding(5.dp).background(colors.foreground, CircleShape))
            }
        }
    }
}
