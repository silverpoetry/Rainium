package silverpoetry.rainium.window

import android.content.res.Resources
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import silverpoetry.rainium.design.preferenceGutter
import silverpoetry.rainium.design.scrollSemantics
import java.io.IOException

/** The local text comes from the same artifacts used by the GN build.
 * Chromium publishes its own credits in the current engine. */
@Composable
internal fun LicensePage(actions: BrowserActions, back: (() -> Unit)?, close: () -> Unit) {
    val context = LocalContext.current
    val resource = actions.noticeResource
    val sections by produceState<List<String>?>(null, context, resource) {
        value = withContext(Dispatchers.IO) {
            try {
                context.resources.openRawResource(resource).bufferedReader(Charsets.UTF_8).use {
                    it.readText().replace("\r\n", "\n").split("\n\n").filter(String::isNotBlank)
                }
            } catch (_: Resources.NotFoundException) {
                emptyList()
            } catch (_: IOException) {
                emptyList()
            }
        }
    }
    var failed by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    SettingsPageLayout(SettingPage.LICENSES.title, "返回设置", back,
        glassEnabled = actions.options[Option.DOCK_BLUR], isContentScrolled = { list.canScrollBackward }) { inset ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxSize().scrollSemantics(list), state = list,
                contentPadding = PaddingValues(start = preferenceGutter, end = preferenceGutter,
                    top = inset.calculateTopPadding() + 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                item {
                    SettingsGroup("浏览器内核") {
                        SettingLink("Chromium", "查看内核和上游组件的许可声明", R.drawable.ic_page) {
                            if (actions.openCredits()) close() else failed = true
                        }
                    }
                    if (failed) Text("暂时无法打开内核声明", color = MaterialTheme.colorScheme.error)
                }
                val parts = sections
                when {
                    parts == null -> item { Text("正在读取许可声明…") }
                    parts.isEmpty() -> item { Text("无法读取组件声明", color = MaterialTheme.colorScheme.error) }
                    else -> items(parts.size, contentType = { "notice" }) { index ->
                        val text = parts[index]
                        val heading = index == 0 || text == "原始声明"
                        SelectionContainer {
                            Text(text, Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                                .then(if (heading) Modifier.semantics { heading() } else Modifier),
                                style = if (heading) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodySmall,
                                color = if (heading) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
