package silverpoetry.rainium.window

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.design.BrowserSearchField
import silverpoetry.rainium.design.EditorSheet

internal val LocalPanelClose = compositionLocalOf<(() -> Unit)?> { null }

@Composable
internal fun AdaptivePanel(title: String, dismiss: () -> Unit, gestures: Boolean = true,
    wideWidth: Dp = 412.dp, content: @Composable ColumnScope.() -> Unit) {
    EditorSheet(title, gestures, wideWidth, dismiss) { close ->
        CompositionLocalProvider(LocalPanelClose provides close) {
            Column(Modifier.fillMaxWidth(), content = content)
        }
    }
}

@Composable
internal fun LibrarySearch(query: String, placeholder: String, modifier: Modifier = Modifier,
    requestEditing: Boolean = false, containerColor: Color? = null, change: (String) -> Unit) {
    BrowserSearchField(query, { change(it.take(256)) }, placeholder, modifier,
        requestEditing = requestEditing, containerColor = containerColor)
}
