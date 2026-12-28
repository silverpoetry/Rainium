package silverpoetry.rainium.window

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import silverpoetry.rainium.browser.AppSelection
import silverpoetry.rainium.browser.BrowserPrompt
import silverpoetry.rainium.design.BrowserCheckbox
import silverpoetry.rainium.design.BrowserDialog
import silverpoetry.rainium.design.BrowserRadioButton
import silverpoetry.rainium.design.scrollSemantics

@Composable
private fun RecipientIcon(app: String) {
    val context = LocalContext.current.applicationContext
    val icon by produceState<Bitmap?>(null, app, context) {
        value = withContext(Dispatchers.IO) {
            try {
                val drawable = context.packageManager.getApplicationIcon(app)
                Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).also {
                    drawable.setBounds(0, 0, it.width, it.height)
                    drawable.draw(Canvas(it))
                }
            } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                null
            } catch (_: RuntimeException) { null }
        }
    }
    Box(Modifier.size(42.dp)) {
        icon?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize()) }
    }
}

@Composable
internal fun ApplicationDialog(request: BrowserPrompt, choices: AppSelection, dismiss: () -> Unit) {
    val multi = choices.items.size > 1
    val scroll = rememberLazyListState()
    var selected by remember(choices) { mutableStateOf(choices.selected) }
    var checked by remember(choices) { mutableStateOf(false) }
    fun answer(accept: Boolean?) {
        dismiss()
        request.answer(accept, accept != null && checked)
    }
    BrowserDialog(onDismissRequest = { answer(null) },
        title = { Text(request.title) },
        bodyScrolls = true,
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp).scrollSemantics(scroll), state = scroll) {
                item {
                    request.paragraphs.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    Spacer(Modifier.height(12.dp))
                }
                items(choices.items, key = { it.packageId }) { app ->
                    val pick = if (multi) Modifier.selectable(app === selected, role = Role.RadioButton) {
                        if (selected !== app) checked = false
                        choices.select(app)
                        selected = app
                    } else Modifier
                    Row(Modifier.fillMaxWidth().then(pick).padding(vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        RecipientIcon(app.packageId)
                        Column(Modifier.weight(1f)) {
                            Text(app.label, style = MaterialTheme.typography.titleMedium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(app.packageId, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (multi) BrowserRadioButton(app === selected, onClick = null)
                    }
                }
                request.checkbox?.let { label ->
                    item {
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .toggleable(checked, role = Role.Checkbox) { checked = it },
                            verticalAlignment = Alignment.CenterVertically) {
                            BrowserCheckbox(checked, null)
                            Spacer(Modifier.width(10.dp))
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        },
        confirmButton = { Action(onClick = { answer(true) }, prominent = true) { Text(request.positive) } },
        dismissButton = { Action(onClick = { answer(false) }) { Text(request.negative) } })
}
