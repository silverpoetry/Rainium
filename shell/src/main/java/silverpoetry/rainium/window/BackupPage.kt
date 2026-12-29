package silverpoetry.rainium.window

import silverpoetry.rainium.design.browserVerticalScroll
import silverpoetry.rainium.design.ActionStyle
import silverpoetry.rainium.design.BrowserButton
import silverpoetry.rainium.design.BrowserListItem
import silverpoetry.rainium.design.CheckboxSetting
import silverpoetry.rainium.design.BrowserProgress
import silverpoetry.rainium.design.BrowserDialog
import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import silverpoetry.rainium.browser.*
import java.io.IOException
import java.time.LocalDate

private val BackupSection.title: String get() = when (this) {
    BackupSection.BOOKMARKS -> "书签和文件夹"
    BackupSection.HISTORY -> "浏览历史"
    BackupSection.HOME -> "主页"
    BackupSection.TOOLBARS -> "工具栏和菜单"
    BackupSection.SEARCH -> "搜索引擎"
    BackupSection.OPTIONS -> "浏览与播放偏好"
}

private val BackupSection.hint: String get() = when (this) {
    BackupSection.BOOKMARKS -> "保留网址、标题和分组"
    BackupSection.HISTORY -> "只包含普通标签的浏览记录"
    BackupSection.HOME -> "快捷网站、组件位置、时钟、普通和无痕壁纸"
    BackupSection.TOOLBARS -> "手机与平板布局、长按和上滑操作、扩展固定位置"
    BackupSection.SEARCH -> "模板、图标和默认引擎，不含联网联想开关"
    BackupSection.OPTIONS -> "标签样式、电脑模式、播放和手势设置"
}

private fun BackupPart.description(): String = when (section) {
    BackupSection.BOOKMARKS, BackupSection.HISTORY ->
        listOfNotNull("新增 " + added + " 条", ("保留本机同网址 " + existing + " 条").takeIf { existing > 0 },
            ("已达容量上限，跳过 " + noSpace + " 条").takeIf { noSpace > 0 }).joinToString("，")
    BackupSection.HOME -> "替换布局及 " + count + " 个快捷网站" + if (details.isNotEmpty()) "，" + details.joinToString("，") else ""
    BackupSection.TOOLBARS -> "替换手机和平板布局" + if (details.isNotEmpty()) "，含 " + details.size + " 个固定扩展位置" else ""
    BackupSection.SEARCH -> "替换为 " + count + " 个引擎，关闭联网联想。默认搜索将使用 " + details.joinToString("、")
    BackupSection.OPTIONS -> "替换 " + count + " 项偏好，包括网页与播放设置"
}

private val additive = setOf(BackupSection.BOOKMARKS, BackupSection.HISTORY)
private val defaults = setOf(BackupSection.BOOKMARKS, BackupSection.HOME, BackupSection.TOOLBARS, BackupSection.OPTIONS)

@Composable
internal fun BackupPage(actions: BrowserActions, transfer: ProfileTransfer, importing: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var choice by rememberSaveable { mutableIntStateOf(if (importing) 0 else defaults.mask()) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var failure by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf<ImportPlan?>(null) }
    var finished by remember { mutableStateOf<TransferSummary?>(null) }
    val sections = BackupSection.entries.filterTo(linkedSetOf()) { choice and (1 shl it.ordinal) != 0 }
    fun issue(message: String) { note = message; failure = true }
    fun perform(message: String, work: suspend () -> Unit) {
        if (busy || actions.profileData.profile == null) return
        busy = true
        failure = false
        note = null
        scope.launch {
            try { work() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: ProfileChangedException) { draft = null; issue("本机设置已变化，请重新选择文件并核对。") }
            catch (e: UnreadableLibrary) {
                issue("部分${e.section.title}无法读取，操作未完成。可以先单独备份其他资料。")
            }
            catch (_: SecurityException) { issue("不能访问所选文件。请重新选择位置。") }
            catch (_: Exception) { issue(message) }
            finally { busy = false }
        }
    }

    val read = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null && uri.scheme == "content") {
            draft = null
            choice = 0
            finished = null
            perform("无法读取备份。请检查文件版本、大小和完整性。") {
                val pending = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { transfer.preview(it) } ?: throw IOException()
                }
                draft = pending
                choice = pending.preview.parts.filter { it.section == BackupSection.BOOKMARKS && it.added > 0 }
                    .map { it.section }.toSet().mask()
            }
        }
    }
    val write = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        if (uri != null && uri.scheme == "content" && sections.isNotEmpty()) {
            perform("导出失败。请检查可用空间和文件权限，勿使用未完成的文件。") {
                finished = withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { transfer.export(sections, it) } ?: throw IOException()
                }
            }
        }
    }
    fun pick() {
        try {
            read.launch(arrayOf("application/zip","application/x-zip-compressed","application/octet-stream"))
        } catch (_: ActivityNotFoundException) { issue("设备上没有可用的文件选择器") }
    }

    fun apply() {
        val pending = draft ?: return
        perform("没有完成导入。请检查可用空间，重新选择文件再试。") {
            // Complete the commit and publish the update even if the user goes back.
            withContext(NonCancellable) {
                val summary = withContext(Dispatchers.IO) { pending.apply(sections) }
                actions.imported(summary)
                finished = summary
                draft = null
            }
        }
    }

    val complete = finished
    val preview = draft?.preview
    Column(modifier.browserVerticalScroll(rememberScrollState()).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (complete != null) {
            SettingsGroup(if (importing) "导入完成" else "备份已保存") {
                complete.parts.forEach { part ->
                    BrowserListItem(headlineContent = { Text(part.section.title) }, supportingContent = {
                        Text(if (importing && part.section in additive) part.description()
                            else if (importing) "已更新" else if (part.section in additive) part.count.toString() + " 条" else "已导出")
                    }, containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)
                }
            }
            if (complete.parts.any { it.section == BackupSection.TOOLBARS && it.details.isNotEmpty() })
                Text("扩展需单独安装。相同扩展安装后，固定位置会生效。", Modifier.padding(horizontal = 12.dp))
            BrowserButton(style = ActionStyle.Outlined, onClick = { finished = null; if (importing) pick() }, modifier = Modifier.fillMaxWidth()) {
                Text(if (importing) "选择其他备份" else "再次备份")
            }
        } else if (importing && preview == null) {
            SettingsGroup("从文件恢复") {
                Text("选择Rainium 导出的 ZIP 文件。检查后可以逐项选择，确认前不会修改本机资料。", Modifier.padding(18.dp))
            }
            BrowserButton(onClick = { pick() }, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                Text("选择备份文件")
            }
        } else {
            val rows = preview?.parts ?: BackupSection.entries.map { BackupPart(it, 0) }
            SettingsGroup(if (importing) "选择要导入的资料" else "选择要备份的资料") {
                for (part in rows) {
                    val key = part.section
                    val checked = key in sections
                    val enabled = !busy && (!importing || key !in additive || part.added > 0)
                    CheckboxSetting(key.title, if (importing) part.description() else key.hint, checked, enabled) {
                        choice = (if (it) sections + key else sections - key).mask()
                        note = null
                    }
                }
            }
            val notice = if (importing) "同网址优先保留本机记录。主页、工具栏、搜索引擎和偏好只在勾选时替换。"
                else "备份未加密，网址可能含有个人信息。请保存在可信的位置。"
            Text(notice + "不包含密码、Cookie、无痕记录、网站授权和扩展程序。",
                Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            BrowserButton(onClick = {
                if (importing) confirm = true else try {
                    write.launch("Rainium 备份-" + LocalDate.now() + ".zip")
                } catch (_: ActivityNotFoundException) { issue("设备上没有可用的文件选择器") }
            }, enabled = !busy && sections.isNotEmpty(), modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                Text(if (importing) "导入所选资料" else "选择保存位置")
            }
            if (importing) TextButton(onClick = { pick() }, enabled = !busy, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("重新选择文件")
            }
        }
        if (busy) BrowserProgress(Modifier.fillMaxWidth())
        note?.let { text ->
            Text(text, Modifier.padding(horizontal = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                color = if (failure) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (confirm) BrowserDialog(
        onDismissRequest = { confirm = false },
        title = { Text("导入所选资料？") },
        text = {
            val replace = sections - additive
            val merge = sections.intersect(additive)
            Text(listOfNotNull(
                if (merge.isNotEmpty()) "合并" + merge.joinToString("、") { it.title } + "，同网址不覆盖。" else null,
                if (replace.isNotEmpty()) "替换本机的" + replace.joinToString("、") { it.title } + "。建议先备份本机资料。" else null
            ).joinToString("\n\n"))
        },
        confirmButton = { Action({ confirm = false; apply() }) { Text("导入") } },
        dismissButton = { Action({ confirm = false }) { Text("取消") } },
    )
}

private fun Set<BackupSection>.mask() = fold(0) { all, section -> all or (1 shl section.ordinal) }
