package silverpoetry.rainium.window

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt
import silverpoetry.rainium.design.LocalMiuix
import top.yukonga.miuix.kmp.nav.core.LocalNavTransitionScope
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import top.yukonga.miuix.kmp.nav.transition.NavTransitions

internal data object SettingsIndexKey : NavKey

/** The saved category and privacy page are the only route state. MIUIX owns the
 * transition, the position and lifecycle of the two visible entries. */
@Composable
internal inline fun <reified T : NavKey> SettingsStack(
    path: T?, modifier: Modifier = Modifier,
    noinline onBack: () -> Unit,
    noinline index: @Composable () -> Unit,
    noinline detail: @Composable (T) -> Unit,
) {
    if (!LocalMiuix.current) {
        MaterialSettingsStack(path, modifier, index, detail)
        return
    }
    val stack = remember {
        if (path == null) navBackStackOf(SettingsIndexKey) else navBackStackOf(SettingsIndexKey, path)
    }
    // Retain the same MIUIX stack across a pop immediately followed by a push.
    // Saved selection owns the destination, including when a tablet changes layout.
    SideEffect {
        when {
            path == null && stack.size > 1 -> stack.removeAt(stack.lastIndex)
            path != null && stack.size == 1 -> stack.add(path)
            path != null && stack.last() != path -> stack[stack.lastIndex] = path
        }
    }
    val currentIndex by rememberUpdatedState(index)
    val currentDetail by rememberUpdatedState(detail)
    val paper = MaterialTheme.colorScheme.surfaceContainerLow
    NavDisplay(stack, modifier.clipToBounds(), onBack = onBack, transition = NavTransitions.MiuixDefault) {
        entry<SettingsIndexKey> {
            Box(Modifier.fillMaxSize().background(paper)) { currentIndex() }
        }
        entry<T> { page ->
            val transition = LocalNavTransitionScope.current
            val corners = rememberWindowCorners()
            // MIUIX owns both the push and predictive pop. Only its foreground entry
            // has negative depth. Clip the complete sheet, including the paper.
            Box(Modifier.fillMaxSize().graphicsLayer {
                shape = corners
                clip = (transition?.relativeDepth ?: 0f) < 0f
            }.background(paper)) { currentDetail(page) }
        }
    }
}

/**
 * One list per live settings path. Retain its scroll and composition while a child owns the
 * pane, without laying it onto the screen or exposing a second set of controls behind the child.
 * An empty path builds no child. Back and interrupted transitions share the same clock.
 */
@Composable
internal fun <T : Any> MaterialSettingsStack(
    path: T?, modifier: Modifier = Modifier,
    index: @Composable () -> Unit,
    detail: @Composable (T) -> Unit
) {
    val obscured = path != null
    val motion = rememberPageMotion(obscured)
    val sign = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    Box(modifier.clipToBounds()) {
        // Use a parent layout node. Skipping placement inside a modifier leaves
        // descendants attached to the same placed node on some Compose versions.
        Layout(
            content = { Box(Modifier.fillMaxSize()) { index() } },
            modifier = Modifier.fillMaxSize()
                .then(if (obscured) Modifier.clearAndSetSemantics {} else Modifier)
                .blockMovingTouches(obscured)
                .graphicsLayer {
                    translationX = (-sign * size.width * .25f * (motion?.progress ?: 0f)).roundToInt().toFloat()
                }
        ) { children, constraints ->
            val measured = children.single().measure(constraints)
            layout(measured.width, measured.height) {
                if (!obscured || motion?.entered != true) measured.place(0, 0)
            }
        }

        if (motion != null) {
            var retained by remember { mutableStateOf(path) }
            if (path != null) SideEffect { retained = path }
            val page = path ?: retained ?: return@Box
            PageSlide(motion, obscured, Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow)) {
                key(page) { detail(page) }
            }
        }
    }
}
