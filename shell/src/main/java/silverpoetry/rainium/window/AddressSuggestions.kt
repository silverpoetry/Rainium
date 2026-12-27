package silverpoetry.rainium.window

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import silverpoetry.rainium.search.SuggestionSource

/** The request and its visible rows belong to one foreground editor and one exact term. */
@Composable
internal fun rememberSuggestions(term: String?): List<String> {
    val source = LocalContext.current.applicationContext as? SuggestionSource ?: return emptyList()
    if (term == null || LocalLifecycleOwner.current.lifecycle.currentStateAsState().value != Lifecycle.State.RESUMED) {
        return emptyList()
    }
    return key(source, term) {
        val rows by produceState(emptyList<String>()) {
            delay(350)
            val hits = source.suggest(term)
            ensureActive()
            value = hits
        }
        rows
    }
}
