package silverpoetry.rainium.window

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.PageReading
import silverpoetry.rainium.design.BrowserLazySheet
import silverpoetry.rainium.design.BrowserSheet

@Composable
internal fun AccessibilityPreferences(actions: BrowserActions) {
    val follow = actions.options[Option.SYSTEM_ZOOM]
    val system = PageReading.systemZoom(LocalConfiguration.current.fontScale)
    val profile = actions.profileRevision
    var manual by remember(profile) { mutableStateOf(actions.defaultZoom()?.let(actions.options::manualZoom)) }
    val percent = if (follow && manual != null) system else manual
    var exceptions by remember(profile, percent, actions.regularPage) { mutableStateOf(actions.zoomExceptions()) }
    var selecting by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<String?>(null) }
    var failure by remember { mutableStateOf(false) }
    val toggle = settingsByPage.getValue(SettingPage.ACCESSIBILITY).single()
    SettingsGroup("默认网页缩放") {
        SettingsToggle(toggle.title, "按系统字号缩放文字和图片，当前为 $system%", follow, percent != null) { enabled ->
            val desired = if (enabled) system else manual ?: 100
            failure = !actions.adjustDefaultZoom(desired)
            if (!failure) actions.options.followSystemZoom(enabled, manual ?: 100)
        }
        if (!follow && percent != null) Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            ZoomControl(percent, 100, "网页比例") { value ->
                actions.adjustDefaultZoom(value).also { ok -> if (ok) manual = value }
            }
        }
        if (percent == null || failure) Text("网页引擎尚未就绪，请稍后重试", Modifier.padding(16.dp),
            color = MaterialTheme.colorScheme.error)
    }
    if (!actions.regularPage || percent == null) return
    SettingsGroup("网站例外") {
        if (exceptions.isEmpty()) {
            Text("所有网站使用默认比例", Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else SettingLink("单独缩放的网站", "${exceptions.size} 个网站", R.drawable.ic_zoom_in) { selecting = true }
    }
    Text("打开网页后，在菜单中选择「网页缩放」即可为该网站单独设置。恢复为默认比例后，网站会从例外中移除。",
        Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium)

    if (selecting) {
        val sites = remember(exceptions) { exceptions.keys.sorted() }
        BrowserLazySheet("单独缩放的网站", { selecting = false }) { finish ->
            items(sites, key = { it }) { host ->
                SettingLink(host, "${exceptions[host]}%", R.drawable.ic_zoom_in) {
                    finish { selecting = false; editing = host }
                }
            }
        }
    }
    editing?.let { host ->
        fun back() {
            editing = null
            selecting = exceptions.isNotEmpty()
        }
        BrowserSheet("网站缩放", ::back) { finish ->
            Text(host, Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.titleMedium)
            ZoomControl(exceptions[host] ?: percent, percent, "此网站") { value ->
                actions.setHostZoom(host, value).also { ok ->
                    if (ok) {
                        exceptions = actions.zoomExceptions()
                        if (host !in exceptions) finish { back() }
                    }
                }
            }
        }
    }
}
