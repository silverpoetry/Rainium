package silverpoetry.rainium.window

import silverpoetry.rainium.design.BrowserField
import silverpoetry.rainium.design.BrowserDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.BrowserPrompt
import silverpoetry.rainium.browser.HttpLogin

/** Plain HTTP can challenge before any page commits. Never label this as a saved website form. */
@Composable
internal fun HttpLoginDialog(request: BrowserPrompt, login: HttpLogin, dismiss: () -> Unit) {
    var user by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var suggestion by remember { mutableStateOf(false) }
    val next = remember { FocusRequester() }
    DisposableEffect(login) {
        val watcher = login.observe { suggestion = it }
        onDispose { watcher.close() }
    }
    fun close(accepted: Boolean) {
        dismiss()
        if (accepted) login.submit(user, secret) else login.cancel()
        user = ""
        secret = ""
    }
    BrowserDialog(
        onDismissRequest = { close(false) },
        secure = true,
        title = { Text(request.title) },
        bodyScrolls = true, text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                request.paragraphs.forEach { Text(it) }
                if (suggestion && user.isEmpty() && secret.isEmpty()) {
                    TextButton(onClick = { login.useSuggestion { name, value -> user = name; secret = value } }) {
                        Text("使用此网站的登录信息")
                    }
                }
                BrowserField(user, { if (it.length <= 4096) user = it }, Modifier.fillMaxWidth(),
                    label = "用户名", singleLine = true,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { next.requestFocus() }))
                BrowserField(secret, { if (it.length <= 4096) secret = it },
                    Modifier.fillMaxWidth().focusRequester(next),
                    label = "密码", singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { close(true) }))
            }
        },
        confirmButton = { Action(onClick = { close(true) }, prominent = true) { Text(request.positive) } },
        dismissButton = { Action(onClick = { close(false) }) { Text(request.negative) } },
    )
}
