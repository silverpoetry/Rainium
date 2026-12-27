package silverpoetry.rainium.window

import silverpoetry.rainium.design.scrollSemantics
import androidx.compose.foundation.lazy.rememberLazyListState
import silverpoetry.rainium.design.BrowserRadioButton
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.BrowserPrompt
import silverpoetry.rainium.browser.DeviceChoices
import silverpoetry.rainium.design.BrowserDialog

@Composable
internal fun DeviceChooserDialog(request: BrowserPrompt, devices: DeviceChoices, dismiss: () -> Unit) {
    var state by remember(devices) { mutableStateOf(devices.state) }
    DisposableEffect(devices) {
        devices.observe { state = it }
        onDispose { devices.observe(null) }
    }
    fun answer(yes: Boolean) {
        dismiss()
        request.answer(yes, false)
    }
    BrowserDialog(onDismissRequest = { answer(false) },
        title = { Text(request.title) },
        bodyScrolls = true,
        text = {
            val itemScroll = rememberLazyListState()
            LazyColumn(state = itemScroll,
                modifier = Modifier.scrollSemantics(itemScroll).fillMaxWidth().heightIn(max = 360.dp).selectableGroup()) {
                item {
                    Text(request.paragraphs.first(), style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(6.dp))
                    Text(request.paragraphs.last(), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(16.dp))
                }
                if (state.items.isEmpty()) item {
                    Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = MaterialTheme.shapes.medium) {
                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (state.scanning) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(12.dp))
                            }
                            Text(if (state.scanning) "正在查找设备" else "没有可用设备，请检查 USB 连接")
                        }
                    }
                }
                items(state.items, key = { it.id }) { item ->
                    val selected = state.selected == item.id
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        .selectable(selected, role = Role.RadioButton) { devices.select(item.id) }
                        .padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        BrowserRadioButton(selected, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(item.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {
            Action(onClick = { answer(true) }, enabled = state.selected != null, prominent = true) { Text(request.positive) }
        },
        dismissButton = { Action(onClick = { answer(false) }) { Text(request.negative) } })
}
