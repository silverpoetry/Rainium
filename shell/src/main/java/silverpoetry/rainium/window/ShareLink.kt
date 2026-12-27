package silverpoetry.rainium.window

import silverpoetry.rainium.design.browserVerticalScroll
import silverpoetry.rainium.design.ActionStyle
import silverpoetry.rainium.design.BrowserButton
import silverpoetry.rainium.design.BrowserField
import silverpoetry.rainium.design.BrowserDialog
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import silverpoetry.rainium.platform.ShareTools
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShareLink(url: String, privateMode: Boolean, dismiss: () -> Unit, title: String? = null) {
    val context = LocalContext.current
    val tools = context.applicationContext as? ShareTools
    val desktop = remember(tools, privateMode) { !privateMode && tools?.canPin() == true }
    var showCode by remember(url) { mutableStateOf(false) }
    var pin by remember(url) { mutableStateOf(false) }
    var error by remember(url) { mutableStateOf<String?>(null) }
    AdaptivePanel("分享链接", dismiss) {
        Column(Modifier.fillMaxWidth().browserVerticalScroll(rememberScrollState()).padding(horizontal = 24.dp)
            .padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("分享链接", style = MaterialTheme.typography.titleLarge)
            if (privateMode) Text("无痕网页的链接会离开浏览器。", color = MaterialTheme.colorScheme.error)
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Text(url, Modifier.fillMaxWidth().heightIn(max = 160.dp).browserVerticalScroll(rememberScrollState())
                    .padding(16.dp), style = MaterialTheme.typography.bodyMedium)
            }
            if (tools != null) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(onClick = { showCode = !showCode }) {
                        Icon(Icons.Outlined.QrCode, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (showCode) "收起二维码" else "二维码")
                    }
                    if (desktop) TextButton(onClick = { pin = true }) {
                        Icon(Icons.Outlined.AddToHomeScreen, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("添加到桌面")
                    }
                }
                if (showCode) {
                    var ready by remember(url) { mutableStateOf(false) }
                    val image by produceState<android.graphics.Bitmap?>(null, url) {
                        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { tools.qrCode(url) }
                        ready = true
                    }
                    val code = image
                    if (code != null) Image(code.asImageBitmap(), "当前链接二维码",
                        Modifier.align(Alignment.CenterHorizontally).sizeIn(maxWidth = 300.dp, maxHeight = 300.dp)
                            .fillMaxWidth().aspectRatio(1f), filterQuality = FilterQuality.None)
                    else if (ready) Text("链接太长，无法生成可扫描的二维码。请复制链接。")
                }
                if (pin) {
                    val host = silverpoetry.rainium.address.WebAddress.parse(url)?.authority.orEmpty()
                    var label by remember { mutableStateOf(title.orEmpty().ifBlank { host }.take(48)) }
                    BrowserDialog(onDismissRequest = { pin = false }, title = { Text("添加到系统桌面") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("桌面会保存此链接，点击后会在普通标签打开 $host。")
                                BrowserField(label, { label = it.take(48) }, Modifier.fillMaxWidth(), label = "名称", singleLine = true)
                            }
                        },
                        confirmButton = {
                            Action(enabled = label.isNotBlank(), onClick = {
                                pin = false
                                if (tools.requestPin(label, url, null)) dismiss()
                                else error = "桌面未接受添加请求。"
                            }) { Text("继续") }
                        },
                        dismissButton = { Action(onClick = { pin = false }) { Text("取消") } })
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
                    val text = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url)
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
