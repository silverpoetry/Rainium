package silverpoetry.rainium.window

import silverpoetry.rainium.design.browserVerticalScroll
import silverpoetry.rainium.design.DiagnosticsInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import silverpoetry.rainium.design.BrowserCheckbox
import silverpoetry.rainium.design.BrowserField
import silverpoetry.rainium.design.BrowserDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.Modifier
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.BrowserPrompt
import silverpoetry.rainium.browser.ExtensionReview

fun extensionPrompt(review: ExtensionReview?, present: Boolean = false, complete: (Boolean) -> Unit): BrowserPrompt {
    if (review == null) return BrowserPrompt("无法读取扩展", listOf(
        "请选择有效的 CRX3 或 ZIP 扩展文件。仅支持 Manifest V3，压缩包不超过 32 MB。签名不符或文件不完整时无法安装。"),
        "知道了", "", null, false) { _, _ -> complete(false) }
    return BrowserPrompt("安装扩展？", review.installationDetails(), "安装", "取消", null, false) { accepted, _ ->
        complete(accepted == true)
    }.withExtension(review, present)
}

@Composable
fun EnginePrompt(request: BrowserPrompt, extensionIcon: android.graphics.Bitmap? = null,
    brandIcon: Int? = null, dismiss: () -> Unit) {
    request.install?.let { consent ->
        key(request) { ExtensionInstallDialog(request, consent, dismiss) }
        return
    }
    request.downloadBytes?.let { size ->
        DownloadOffer(request, size, dismiss)
        return
    }
    request.applications?.let { choices ->
        key(request) { ApplicationDialog(request, choices, dismiss) }
        return
    }
    request.devices?.let { devices ->
        key(request) { DeviceChooserDialog(request, devices, dismiss) }
        return
    }
    request.field?.let { field ->
        key(field) { PagePickerDialog(field, dismiss) }
        return
    }
    request.authentication?.let {
        key(request) { HttpLoginDialog(request, it, dismiss) }
        return
    }
    val scroll = key(request) { rememberScrollState() }
    var input by remember(request) { mutableStateOf(request.input) }
    val focus = remember(request) { androidx.compose.ui.focus.FocusRequester() }
    var checked by remember(request) { mutableStateOf(request.checked) }
    fun answer(accepted: Boolean?) {
        dismiss()
        request.answer(accepted, checked)
    }
    BrowserDialog(onDismissRequest = { answer(null) },
        icon = if (extensionIcon != null && !extensionIcon.isRecycled) {
            { Image(extensionIcon.asImageBitmap(), null, Modifier.size(44.dp)) }
        } else null,
        title = { Text(request.title) },
        bodyScrolls = true, text = {
            Column(Modifier.fillMaxWidth().browserVerticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                val extension = request.extension
                if (extension?.signerId != null)
                    SignedExtensionDetails(extension, request.sameExtension, request.paragraphs)
                else if (request.diagnostics) {
                    DiagnosticsInfo(request.paragraphs) {
                        if (brandIcon != null) Image(painterResource(brandIcon), null, Modifier.size(66.dp))
                        else Icon(Icons.Outlined.Info, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurface)
                    }
                } else request.paragraphs.forEach { Text(it) }
                input?.let { value ->
                    BrowserField(
                        value = value, onValueChange = { text ->
                            request.editInput(text)
                            input = request.input
                        },
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        singleLine = true, label = "回复网页",
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { answer(true) }),
                    )
                    LaunchedEffect(request) { focus.requestFocus() }
                }
                request.checkbox?.let { label ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .toggleable(checked, role = Role.Checkbox) { checked = it },
                        verticalAlignment = Alignment.CenterVertically) {
                        BrowserCheckbox(checked, null)
                        Spacer(Modifier.width(10.dp))
                        Text(label)
                    }
                }
            }
        },
        confirmButton = { Action(onClick = { answer(true) }, prominent = !request.diagnostics && request.negative.isNotBlank()) { Text(request.positive) } },
        dismissButton = {
            if (request.negative.isNotBlank()) Action(onClick = { answer(false) }) { Text(request.negative) }
        })
}
