package silverpoetry.rainium.design

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Inspection, immediate settings and single choices. The sheet owns the only vertical scroll.
 * Place plain text one gutter inside the edge. Cards already have their own internal padding. */
@Composable
fun BrowserSheet(
    title: String, onDismissRequest: () -> Unit,
    enabled: Boolean = true, inset: Dp = 12.dp,
    scrollState: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.(finish: SheetFinish) -> Unit,
) {
    BrowserSheetHost(title, enabled, onDismissRequest, scrollOffset = { scrollState.value.toFloat() }) { padding, finish ->
        Column(Modifier.fillMaxWidth().browserVerticalScroll(scrollState)
            .padding(padding).padding(horizontal = inset)) { content(finish) }
    }
}

/** Single-choice lists share one selection group. Context belongs above the options. */
@Composable
fun BrowserChoiceSheet(
    title: String, onDismissRequest: () -> Unit, summary: String? = null,
    content: @Composable ColumnScope.(finish: SheetFinish) -> Unit,
) {
    BrowserSheet(title, onDismissRequest, inset = 0.dp) { finish ->
        if (!summary.isNullOrBlank()) {
            Text(summary, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DialogGroup {
            Column(Modifier.fillMaxWidth().selectableGroup()) { content(finish) }
        }
    }
}

/** Long lists share the sheet's measured header, including restored positions and large text. */
@Composable
fun BrowserLazySheet(
    title: String, onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    content: LazyListScope.(finish: SheetFinish) -> Unit,
) {
    BrowserSheetHost(title, true, onDismissRequest, scrollOffset = {
        if (state.firstVisibleItemIndex > 0) 1f else state.firstVisibleItemScrollOffset.toFloat()
    }) { padding, finish ->
        LazyColumn(modifier.fillMaxWidth().scrollSemantics(state), state = state,
            contentPadding = padding) { content(finish) }
    }
}
