package silverpoetry.rainium.window

import silverpoetry.rainium.design.scrollSemantics
import silverpoetry.rainium.design.BrowserRadioButton
import silverpoetry.rainium.design.BrowserCheckbox
import silverpoetry.rainium.design.BrowserDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.WebChoice

/** Single choice commits on tap. Multiple choice remains local until confirmation. */
@Composable
internal fun WebChoiceDialog(request: WebChoice) {
    var selected by remember(request) { mutableStateOf(request.initial) }
    val list = rememberLazyListState((request.initial.minOrNull()?.minus(1) ?: 0).coerceAtLeast(0))
    val colors = MaterialTheme.colorScheme
    BrowserDialog(
        onDismissRequest = request::cancel,
        title = { Text(request.actionTitle ?: if (request.multiple) "多选 · 已选 ${selected.size} 项" else "请选择") },
        bodyScrolls = true, text = {
            LazyColumn(Modifier.fillMaxWidth().scrollSemantics(list).heightIn(max = 440.dp)
                .then(if (request.multiple || request.actionTitle != null) Modifier else Modifier.selectableGroup()), state = list) {
                itemsIndexed(request.rows) { index, row ->
                    if (row.heading) {
                        Text(row.label, Modifier.padding(start = 8.dp, top = 14.dp, bottom = 6.dp)
                            .semantics { heading() }, color = colors.primary, style = MaterialTheme.typography.labelLarge)
                    } else {
                        val checked = index in selected
                        val action = if (request.actionTitle != null) {
                            Modifier.clickable(enabled = row.enabled, role = Role.Button) { request.confirm(setOf(index)) }
                        } else if (request.multiple) {
                            Modifier.toggleable(checked, row.enabled, Role.Checkbox) {
                                selected = if (it) selected + index else selected - index
                            }
                        } else {
                            Modifier.selectable(checked, row.enabled, Role.RadioButton) { request.confirm(setOf(index)) }
                        }
                        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).then(action).padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            if (request.multiple) BrowserCheckbox(checked, null, enabled = row.enabled)
                            else if (request.actionTitle == null) BrowserRadioButton(checked, null, enabled = row.enabled)
                            Text(row.label, color = colors.onSurface.copy(alpha = if (row.enabled) 1f else .38f),
                                style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        },
        dismissButton = { Action(onClick = request::cancel) { Text("取消") } },
        confirmButton = {
            if (request.multiple) Action(onClick = { request.confirm(selected) }) { Text("确定") }
        },
    )
}
