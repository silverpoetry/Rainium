package silverpoetry.rainium.window

import silverpoetry.rainium.design.browserVerticalScroll
import silverpoetry.rainium.design.panelVerticalScroll
import silverpoetry.rainium.design.BrowserButton
import silverpoetry.rainium.design.BrowserDialog
import silverpoetry.rainium.design.rememberDialogClose
import android.view.View
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.font.FontFamily
import silverpoetry.rainium.browser.CertificateInfo
import silverpoetry.rainium.browser.CertificateSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.CertificateWarning
import silverpoetry.rainium.browser.CertificateWarning.Action
import silverpoetry.rainium.browser.CertificateWarning.Status
import silverpoetry.rainium.browser.NetworkProblem

/** The document remains mounted to own the native decision. There is only one interactive warning. */
@Composable
internal fun CertificatePage(warning: CertificateWarning, content: View, source: () -> CertificateSource?, answer: (Action) -> Unit) {
    DisposableEffect(content) {
        val original = content.importantForAccessibility
        val group = content as? android.view.ViewGroup
        val originalFocus = group?.descendantFocusability
        content.clearFocus()
        content.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        group?.descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
        onDispose {
            content.importantForAccessibility = original
            if (group != null && originalFocus != null) group.descendantFocusability = originalFocus
        }
    }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var details by remember(warning) { mutableStateOf(false) }
    if (details) WarningDetails(warning, source, { details = false }) {
        details = false
        answer(Action.SHOW_ORIGINAL)
    }
    val message = when (warning.problem) {
        NetworkProblem.CERT_AUTHORITY -> "无法确认此网站的证书来源。"
        NetworkProblem.CERT_DATE -> "证书已过期或尚未生效，请检查系统时间。"
        NetworkProblem.CERT_NAME -> "证书与当前网址不匹配。"
        else -> "此网站的安全证书无效。"
    }
    Surface(Modifier.fillMaxSize().semantics { paneTitle = "网站安全警告" }, color = colors.surface) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val compact = maxHeight < 420.dp
            val gutter = if (maxWidth < 360.dp) 20.dp else 28.dp
            Column(Modifier.fillMaxSize().browserVerticalScroll(rememberScrollState()).heightIn(min = maxHeight)
                .padding(horizontal = gutter, vertical = if (compact) 16.dp else 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Column(Modifier.widthIn(max = 488.dp).fillMaxWidth()) {
                    Icon(painterResource(R.drawable.ic_certificate_warning), null, tint = colors.error,
                        modifier = Modifier.size(if (compact) 38.dp else 52.dp))
                    Spacer(Modifier.height(if (compact) 12.dp else 24.dp))
                    Text("无法验证网站身份", modifier = Modifier.semantics { heading() },
                        style = type.headlineSmall, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(8.dp))
                    Text(warning.authority, style = type.titleMedium.copy(textDirection = TextDirection.Ltr),
                        color = colors.onSurface, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(16.dp))
                    Text(message + "继续访问可能泄露密码。", style = type.bodyLarge, color = colors.onSurfaceVariant)
                    if (warning.status == Status.BLOCKED) {
                        Spacer(Modifier.height(12.dp))
                        Text("此连接已被阻止，无法继续访问。", style = type.bodyMedium, color = colors.error)
                    }
                    TextButton(onClick = { details = true }, contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("连接详情")
                    }
                    Spacer(Modifier.height(if (compact) 4.dp else 16.dp))
                    val submitting = warning.status == Status.SUBMITTED
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (warning.status == Status.CAN_CONTINUE || submitting) {
                            TextButton(onClick = { answer(Action.CONTINUE) }, enabled = !submitting,
                                colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                                modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(if (submitting) "正在连接…" else "继续访问（不安全）")
                            }
                        } else if (warning.status == Status.UNKNOWN) {
                            TextButton(onClick = { answer(Action.SHOW_ORIGINAL) }, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text("原始警告")
                            }
                        }
                        BrowserButton(onClick = { answer(Action.LEAVE) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("安全返回")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WarningDetails(
    warning: CertificateWarning,
    source: () -> CertificateSource?,
    close: () -> Unit,
    original: () -> Unit,
) {
    val certificate by produceState<CertificateInfo?>(initialValue = null, warning) {
        val leaf = source() ?: return@produceState
        value = withContext(Dispatchers.Default) { leaf.read() }
    }
    val problem = when (warning.error) {
        -200 -> "ERR_CERT_COMMON_NAME_INVALID"
        -201 -> "ERR_CERT_DATE_INVALID"
        -202 -> "ERR_CERT_AUTHORITY_INVALID"
        -206 -> "ERR_CERT_REVOKED"
        -207 -> "ERR_CERT_INVALID"
        else -> "证书错误（${warning.error}）"
    }
    BrowserDialog(
        onDismissRequest = close,
        title = { Text("连接详情") },
        bodyScrolls = true, text = {
            Column(Modifier.fillMaxWidth().panelVerticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                DetailLine("网站", "https://" + warning.authority)
                DetailLine("错误代码", problem)
                certificate?.let { cert ->
                    val formatter = DateFormat.getDateInstance(DateFormat.MEDIUM)
                    DetailLine("证书有效期", formatter.format(Date(cert.validFrom)) + " 至 " +
                        formatter.format(Date(cert.validUntil)))
                    DetailLine("SHA-256 指纹", cert.fingerprint.chunked(16).joinToString("\n"), true)
                }
                Text("请向网站管理员核对地址和证书。继续访问不会将证书安装到系统。",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = rememberDialogClose(original)) { Text("查看原始警告") }
            }
        },
    )
}

@Composable
private fun DetailLine(label: String, value: String, fixedWidth: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
            color = MaterialTheme.colorScheme.onSurface, fontFamily = if (fixedWidth) FontFamily.Monospace else null)
    }
}
