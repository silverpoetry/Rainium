package silverpoetry.rainium.window

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import silverpoetry.rainium.browser.BrowserCommand
import silverpoetry.rainium.design.browserVerticalScroll

/** The system owns the preview, copy action, recipients and cancellation. */
internal fun Context.sendShare(url: String, pageTitle: String, image: Uri? = null): String? {
    val target = Intent(Intent.ACTION_SEND)
    if (image == null) {
        val title = shareTitle(pageTitle, url, Uri.parse(url).host.orEmpty())
        target.setType("text/plain").putExtra(Intent.EXTRA_TEXT, url)
            .putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TITLE, title)
    } else {
        target.setType("image/png").putExtra(Intent.EXTRA_STREAM, image)
        target.clipData = ClipData.newUri(contentResolver, "二维码", image)
        target.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return try {
        startActivity(Intent.createChooser(target, null))
        null
    } catch (_: ActivityNotFoundException) {
        "没有可用的分享应用"
    } catch (_: SecurityException) {
        "系统不允许分享此内容"
    }
}

@Composable
internal fun LaunchShare(url: String, title: String, qr: Boolean, actions: BrowserActions) {
    val context = LocalContext.current
    val source = actions.shareTarget
    LaunchedEffect(url, qr, source) {
        val image = if (qr) withContext(Dispatchers.Default) { ShareCodeProvider.create(context, url) } else null
        val current = actions.context()
        if (source == null || actions.shareTarget != source) return@LaunchedEffect
        val valid = current.enabled(BrowserCommand.SHARE) && source.first == current.state.selected &&
            source.second == current.state.address
        actions.dismiss()
        if (valid) {
            val failure = if (qr && image == null) "链接过长，无法生成二维码，请改用分享链接"
                else context.sendShare(url, title, image)
            if (failure != null) actions.showInstallMessage(failure)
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
