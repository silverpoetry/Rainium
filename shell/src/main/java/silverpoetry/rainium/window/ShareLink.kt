package silverpoetry.rainium.window

import silverpoetry.rainium.design.browserVerticalScroll
import silverpoetry.rainium.design.ActionStyle
import silverpoetry.rainium.design.BrowserButton
import androidx.compose.foundation.clickable
import silverpoetry.rainium.browser.BrowserCommand
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.QrCode
import androidx.compose.material.icons.outlined.Language
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import silverpoetry.rainium.scanner.ShareCode
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShareLink(url: String, pageTitle: String, privateMode: Boolean, dismiss: () -> Unit, desktop: (() -> Unit)? = null) {
    val context = LocalContext.current
    val host = remember(url) { android.net.Uri.parse(url).host.orEmpty() }
    val title = remember(url, pageTitle) { shareTitle(pageTitle, url, host) }
    var showCode by remember(url) { mutableStateOf(false) }
    var error by remember(url) { mutableStateOf<String?>(null) }
    AdaptivePanel("分享链接", dismiss) {
        Column(Modifier.fillMaxWidth().browserVerticalScroll(rememberScrollState()).padding(horizontal = 24.dp)
            .padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("分享链接", style = MaterialTheme.typography.titleLarge)
            if (privateMode) Text("无痕网页的链接会离开浏览器。", color = MaterialTheme.colorScheme.error)
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SiteIcon(url.takeUnless { privateMode }, Modifier.size(36.dp)) {
                            Icon(Icons.Outlined.Language, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2,
                                overflow = TextOverflow.Ellipsis)
                            if (title != host && host.isNotEmpty()) Text(host, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                                overflow = TextOverflow.MiddleEllipsis)
                        }
                    }
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        Text(url, Modifier.fillMaxWidth().heightIn(max = 108.dp).browserVerticalScroll(rememberScrollState()),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(onClick = { showCode = !showCode }) {
                        Icon(Icons.Outlined.QrCode, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (showCode) "收起二维码" else "二维码")
                    }
                    if (desktop != null) TextButton(onClick = desktop) {
                        Icon(Icons.Outlined.AddToHomeScreen, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("添加到桌面")
                    }
                }
                if (showCode) {
                    var ready by remember(url) { mutableStateOf(false) }
                    val image by produceState<android.graphics.Bitmap?>(null, url) {
                        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { ShareCode.bitmap(url) }
                        ready = true
                    }
                    val code = image
                    if (code != null) Image(code.asImageBitmap(), "当前链接二维码",
                        Modifier.align(Alignment.CenterHorizontally).sizeIn(maxWidth = 300.dp, maxHeight = 300.dp)
                            .fillMaxWidth().aspectRatio(1f), filterQuality = FilterQuality.None)
                    else if (ready) Text("链接太长，无法生成可扫描的二维码。请复制链接。")
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BrowserButton(style = ActionStyle.Outlined, modifier = Modifier.weight(1f), onClick = {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    val clip = ClipData.newPlainText("链接", url)
                    clip.description.extras = PersistableBundle().apply {
                        putBoolean("android.content.extra.IS_SENSITIVE", true)
                    }
                    try {
                        if (clipboard == null) error = "剪贴板不可用" else {
                            clipboard.setPrimaryClip(clip)
                            if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, "链接已复制", Toast.LENGTH_SHORT).show()
                            dismiss()
                        }
                    } catch (_: SecurityException) { error = "系统不允许复制链接" }
                }) { Text("复制链接") }
                BrowserButton(modifier = Modifier.weight(1f), onClick = {
                    // Preserve a machine-readable URL for receivers that open the text directly.
                    val text = Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, url)
                        .putExtra(Intent.EXTRA_SUBJECT, title)
                        .putExtra(Intent.EXTRA_TITLE, title)
                    try {
                        context.startActivity(Intent.createChooser(text, null))
                        dismiss()
                    } catch (_: ActivityNotFoundException) { error = "没有可用的分享应用" }
                    catch (_: SecurityException) { error = "系统不允许分享" }
                }) { Text("分享至…") }
            }
        }
    }
}

internal fun shareTitle(pageTitle: String, url: String, host: String): String {
    val title = pageTitle.trim().takeIf { it.isNotBlank() && it != url }
        ?.take(220)?.replace(Regex("[\\p{Cc}\\p{Cf}]+"), " ")?.trim()
    return title?.takeIf { it.isNotBlank() } ?: host.ifBlank { "网页链接" }
}

@Composable
internal fun DesktopPanel(dismiss: () -> Unit, add: (Boolean) -> Unit) {
    AdaptivePanel("添加到桌面", dismiss) {
        Column(Modifier.fillMaxWidth().browserVerticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Text("添加到桌面", Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                style = MaterialTheme.typography.titleLarge)
            DesktopOption(BrowserCommand.PIN_DESKTOP, "创建快捷方式", "用浏览器打开这个网页") { add(false) }
            DesktopOption(BrowserCommand.DESKTOP, "安装网页应用", "在独立窗口中打开网站") { add(true) }
        }
    }
}

@Composable
private fun DesktopOption(icon: BrowserCommand, title: String, hint: String, choose: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = choose).padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        ToolbarGlyph(icon, modifier = Modifier.size(24.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

internal fun openShortcutSettings(context: android.content.Context) {
    val permissions = Intent("miui.intent.action.APP_PERM_EDITOR").setPackage("com.miui.securitycenter")
        .putExtra("extra_pkgname", context.packageName)
    val details = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        android.net.Uri.fromParts("package", context.packageName, null))
    for (intent in listOf(permissions, details)) {
        try {
            context.startActivity(intent)
            return
        } catch (_: ActivityNotFoundException) {
        } catch (_: SecurityException) { }
    }
    Toast.makeText(context, "请在系统设置里查看应用权限", Toast.LENGTH_SHORT).show()
}
