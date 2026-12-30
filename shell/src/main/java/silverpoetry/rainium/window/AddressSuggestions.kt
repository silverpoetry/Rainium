package silverpoetry.rainium.window

import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import silverpoetry.rainium.feature.search.fetchSuggestions
import silverpoetry.rainium.search.SuggestionProvider

/** The request and its visible rows belong to one foreground editor and one exact term. */
@Composable
internal fun rememberSuggestions(provider: SuggestionProvider?, term: String?): List<String> {
    if (provider == null) return emptyList()
    if (term == null || LocalLifecycleOwner.current.lifecycle.currentStateAsState().value != Lifecycle.State.RESUMED) {
        return emptyList()
    }
    return key(provider, term) {
        val rows by produceState(emptyList<String>()) {
            delay(350)
            val hits = fetchSuggestions(provider, term)
            ensureActive()
            value = hits
        }
        rows
    }
}
