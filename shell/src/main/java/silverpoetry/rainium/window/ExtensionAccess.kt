package silverpoetry.rainium.window

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.design.BrowserDialog
import silverpoetry.rainium.design.browserVerticalScroll

internal val AccessScope.title get() = when (this) {
    AccessScope.LIMITED -> "基础权限"
    AccessScope.SENSITIVE -> "涉及个人数据"
    AccessScope.BROAD -> "广泛权限"
}

@Composable
internal fun AccessScope.ink(): Color {
    val light = MaterialTheme.colorScheme.surface.luminance() > .45f
    return when (this) {
        AccessScope.LIMITED -> if (light) Color(0xff16755E) else Color(0xff71DCC0)
        AccessScope.SENSITIVE -> if (light) Color(0xff925500) else Color(0xffF7C070)
        AccessScope.BROAD -> if (light) Color(0xffB83935) else Color(0xffFF9991)
    }
}

@Composable
internal fun AccessMeter(scope: AccessScope, modifier: Modifier = Modifier) {
    val ink = scope.ink()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(scope.title, color = ink, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            repeat(3) { i ->
                Spacer(Modifier.weight(1f).height(5.dp).background(if (i <= scope.ordinal) ink
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = .13f), CircleShape))
            }
        }
    }
}

@Composable
internal fun AccessLine(text: String, key: String, scope: AccessScope, modifier: Modifier = Modifier) {
    val ink = scope.ink()
    val icon = when (key) {
        "tabs", "activeTab", "tabGroups", "sessions" -> R.drawable.ic_card
        "storage", "unlimitedStorage", "downloads" -> R.drawable.ic_folder
        "cookies", "privacy" -> R.drawable.ic_private_view
        "history", "webNavigation", "alarms" -> R.drawable.ic_history
        "bookmarks", "topSites" -> R.drawable.ic_bookmark
        "clipboardWrite", "clipboardRead" -> R.drawable.ic_edit
        "sites", "webRequest", "webRequestBlocking", "declarativeNetRequest", "proxy" -> R.drawable.ic_globe
        "scripting", "userScripts", "offscreen" -> R.drawable.ic_page
        else -> R.drawable.ic_extensions
    }
    Row(modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(34.dp).background(ink.copy(alpha = .11f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(19.dp), tint = ink)
        }
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun ExtensionInstallDialog(request: BrowserPrompt, consent: InstallConsent, dismiss: () -> Unit) {
    val scope = remember { AccessScope.of(consent.apis, consent.sites) }
    val image = remember { android.graphics.Bitmap.createBitmap(consent.pixels, 96, 96,
        android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap() }
    var restricted by remember { mutableStateOf(consent.canWithhold) }
    var ready by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf(false) }
    fun answer(accept: Boolean) {
        if (accept && !ready) return
        dismiss()
        request.answer(accept, consent.canWithhold && restricted)
    }
    BrowserDialog(onDismissRequest = { answer(false) }, bodyScrolls = true,
        title = { Text(request.title) }, text = {
            val view = LocalView.current
            DisposableEffect(view) {
                val previous = view.filterTouchesWhenObscured
                view.filterTouchesWhenObscured = true
                onDispose { view.filterTouchesWhenObscured = previous }
            }
            LaunchedEffect(view) {
                withFrameNanos { }
                delay(consent.guardMillis)
                ready = true
            }
            val colors = MaterialTheme.colorScheme
            Column(Modifier.fillMaxWidth().browserVerticalScroll(rememberScrollState())) {
                Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Image(image, null, Modifier.size(56.dp).background(colors.surfaceContainerHigh,
                        RoundedCornerShape(15.dp)).padding(8.dp))
                    if (consent.apis.isEmpty() && consent.sites.isEmpty() && request.paragraphs.isNotEmpty())
                        Text("请确认以下权限", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    else AccessMeter(scope, Modifier.weight(1f))
                }
                if (request.paragraphs.isNotEmpty()) {
                    Text("申请的权限", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                    for (warning in request.paragraphs) AccessLine(warning, "sites", scope)
                } else if (consent.apis.isEmpty() && consent.sites.isEmpty()) {
                    Text("未申请额外权限", style = MaterialTheme.typography.bodyMedium)
                }
                if (request.paragraphs.isEmpty() || details) {
                    consent.apis.forEach { AccessLine(permissionSummary(it), it, AccessScope.of(listOf(it), emptyList())) }
                    consent.sites.forEach { AccessLine(siteLabel(it), "sites", AccessScope.of(emptyList(), listOf(it))) }
                }
                if (details) {
                    Text("v" + consent.version + "  ·  " + consent.id, style = MaterialTheme.typography.bodySmall)
                }
                Text(if (details) "收起详情" else "查看权限和扩展 ID", color = colors.primary,
                    modifier = Modifier.clickable(role = Role.Button) { details = !details }.padding(vertical = 12.dp))
                if ("userScripts" in consent.apis) {
                    Text("需要运行用户脚本时，请在扩展详情中单独开启。", style = MaterialTheme.typography.bodySmall)
                }
                if (consent.canWithhold) {
                    SettingsToggle("仅在点击时访问网站", if (restricted) null else "允许访问所有申请的网站",
                        restricted) { restricted = it }
                }
                if (consent.privateAccess) {
                    AccessLine("按当前设置，此扩展也能在无痕标签页运行。", "privacy", AccessScope.SENSITIVE)
                }
            }
        },
        confirmButton = { Action(onClick = { answer(true) }, enabled = ready, prominent = true) { Text(request.positive) } },
        dismissButton = { Action(onClick = { answer(false) }) { Text(request.negative.ifBlank { "取消" }) } })
}
