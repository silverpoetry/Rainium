package silverpoetry.rainium.window

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import silverpoetry.rainium.browser.BrowsingMode
import silverpoetry.rainium.browser.TabInfo
import silverpoetry.rainium.browser.WindowState

internal suspend fun awaitSelection(target: TabInfo, updates: Flow<WindowState>): Boolean =
    withTimeoutOrNull(750) { updates.first { it.selected == target || target !in it.tabs } }?.selected == target

/** Snapshot only tab identities. A background insertion or the previous home is not an arrival. */
internal class NewTabRequest(before: WindowState, private val mode: BrowsingMode, val origin: TransformOrigin) {
    private val source = before.selected
    private val existing = before.tabs

    enum class Phase { WAITING, ARRIVING, CANCELLED }

    suspend fun awaitHome(updates: Flow<WindowState>): Boolean =
        withTimeoutOrNull(1500) { updates.first { phase(it) != Phase.WAITING } }?.let(::phase) == Phase.ARRIVING

    // A new-tab replacement is a real extension document. It can release the
    // overview, but must never trigger the scale-in of the local homepage.
    suspend fun awaitDestination(updates: Flow<WindowState>): Boolean =
        withTimeoutOrNull(1500) { updates.first { phase(it) != Phase.WAITING } }?.let { state ->
            phase(state) == Phase.ARRIVING || (mode == BrowsingMode.REGULAR &&
                state.selected?.mode == mode && state.selected !in existing &&
                state.selected != source && state.address.startsWith("chrome-extension://"))
        } == true

    fun phase(state: WindowState): Phase {
        val selected = state.selected ?: return Phase.WAITING
        return when {
            selected == source -> Phase.WAITING
            selected.mode != mode || selected in existing -> Phase.CANCELLED
            state.home -> Phase.ARRIVING
            state.address.isEmpty() -> Phase.WAITING
            else -> Phase.CANCELLED
        }
    }
}

@Composable
internal fun rememberTabArrival(actions: BrowserActions, state: WindowState, contentReady: Boolean): Modifier {
    val request = actions.newTab ?: return Modifier
    val phase = request.phase(state)
    if (phase != NewTabRequest.Phase.ARRIVING) {
        LaunchedEffect(request, phase) {
            // A rejected open has no completion callback. Never animate a much later new home.
            if (phase == NewTabRequest.Phase.WAITING) delay(1500)
            actions.finishArrival(request)
        }
        return Modifier
    }
    val progress = remember(request, state.selected) { Animatable(0f) }
    LaunchedEffect(progress, contentReady) {
        if (!contentReady) return@LaunchedEffect
        progress.animateTo(1f, BrowserMotion.overview(open = true))
        actions.finishArrival(request)
    }
    return Modifier.graphicsLayer {
        val p = progress.value
        transformOrigin = request.origin
        scaleX = .78f + .22f * p
        scaleY = scaleX
        alpha = .35f + .65f * p
    }
}
