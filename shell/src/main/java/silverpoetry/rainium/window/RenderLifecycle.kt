package silverpoetry.rainium.window

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import silverpoetry.rainium.design.LocalMiuix

/** A retained page can still be visible during a transition. Only an opaque,
 * full-window destination at rest can suppress drawing. Keep the underlying
 * layout, native views and media attached, including for system snapshots. */
@Immutable
internal data class RenderLifecycle(
    val started: Boolean,
    val covered: Boolean = false,
    val obscured: Boolean = false,
) {
    val active get() = started && !covered
    val canSample get() = active && !obscured

    // The local wallpaper is part of the same draw pass. Keep it through a
    // transition without enabling any readback from a covered web surface.
    fun canDrawBackdrop(homeVisible: Boolean) = if (homeVisible) active else canSample

    fun behind(requested: Boolean, opaque: Boolean): RenderLifecycle = when {
        !requested || covered -> this
        opaque -> copy(covered = true, obscured = true)
        obscured -> this
        else -> copy(obscured = true)
    }

    fun behind(requested: Boolean, entered: Boolean, paper: Color) =
        behind(requested, opaque = entered && paper.alpha == 1f)

    fun behind(requested: Boolean, motion: PageMotion?, paper: Color) =
        behind(requested, motion?.entered == true, paper)
}

// One owner per browser window. STARTED includes visible, unfocused split-screen panes.
@Composable
internal fun windowRendering(): RenderLifecycle {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state = lifecycle.currentStateFlow.collectAsState()
    val started by remember(state) { derivedStateOf { state.value.isAtLeast(Lifecycle.State.STARTED) } }
    return remember(started) { RenderLifecycle(started) }
}

private val skipContent = Modifier.drawWithContent { }

internal fun Modifier.renderContent(lifecycle: RenderLifecycle): Modifier =
    if (lifecycle.covered) then(skipContent) else this

// Use the very same colors for coverage decisions and for painting the destination.
@Composable
internal fun collectionPaper(): Color {
    val colors = MaterialTheme.colorScheme
    return if (LocalMiuix.current) colors.background else colors.surface
}

@Composable
internal fun overviewPaper(): Color {
    val colors = MaterialTheme.colorScheme
    return if (LocalMiuix.current) colors.surfaceContainerLow else colors.surfaceContainer
}
