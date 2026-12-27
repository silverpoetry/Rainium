package silverpoetry.rainium.design

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** The Material tab indicator carries the current location. Keep filter chips
 * exclusively for folders inside the bookmarks tab. */
@Composable
fun LibraryTabs(history: Boolean, onSwitch: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    PrimaryTabRow(
        selectedTabIndex = if (history) 1 else 0,
        modifier = Modifier.widthIn(max = 264.dp),
        containerColor = Color.Transparent,
        divider = {},
    ) {
        repeat(2) { index ->
            val past = index == 1
            Tab(
                selected = history == past,
                onClick = { if (past != history) onSwitch(past) },
                selectedContentColor = colors.primary,
                unselectedContentColor = colors.onSurfaceVariant,
            ) {
                Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                    Text(if (past) "历史记录" else "书签", style = MaterialTheme.typography.titleSmall,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** One header for the installed browser and the offline interaction sample. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryHeader(
    history: Boolean,
    query: String,
    onQuery: (String) -> Unit,
    onSwitch: (Boolean) -> Unit,
    back: () -> Unit,
    selectionTitle: String? = null,
    tabs: @Composable (Boolean, (Boolean) -> Unit) -> Unit = { current, change -> LibraryTabs(current, change) },
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "返回") }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            if (selectionTitle != null) {
                Text(selectionTitle, style = MaterialTheme.typography.titleLarge)
            } else tabs(history, onSwitch)
        }
        actions()
    }
    if (selectionTitle == null) {
        BrowserSearchField(query, { onQuery(it.take(256)) }, if (history) "搜索历史记录" else "搜索书签",
            Modifier.padding(horizontal = preferenceGutter, vertical = 6.dp))
    }
}
