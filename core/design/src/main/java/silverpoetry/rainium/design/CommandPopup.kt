package silverpoetry.rainium.design

import android.view.View
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.glass.GlassDropdownPopup
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import androidx.compose.ui.graphics.vector.ImageVector
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassSecondaryPopup

/** A list row can be recycled, scrolled or clipped. Only its anchor lives in
 * the row. MIUIX places the menu and handles outside presses in the window. */
private class CommandHost(val view: View) {
    var menu by mutableStateOf<AnchoredCommands?>(null)
        private set
    var transitionId by mutableIntStateOf(0)
        private set

    fun show(next: AnchoredCommands) {
        if (menu === next) return
        // A dropdown cannot inherit a button's in-flight transform (or vice versa).
        menu?.let { previous ->
            if (previous.visible) previous.dismiss()
            previous.visible = false
            transitionId++
        }
        menu = next
    }

    fun release(owner: AnchoredCommands) {
        if (menu !== owner) return
        // Recreate both transitions in their closed state. Otherwise the running
        // spring interpolates from the idle anchor's zero radius and can go negative.
        transitionId++
        menu = null
    }
}

private class AnchoredCommands(
    val dismiss: () -> Unit,
    val trigger: GlassPopupAnchor? = null,
    val glyph: @Composable () -> Unit = {},
    val items: @Composable ColumnScope.() -> Unit,
) {
    var anchor by mutableStateOf(Rect.Zero)
    var visible by mutableStateOf(false)
    var choices by mutableStateOf<ChoicePage?>(null)
}

private class ChoicePage(
    val title: String, val icon: ImageVector, val options: List<String>, val selected: Int,
    val anchor: Rect, val pick: (Int) -> Unit,
) {
    var expanded by mutableStateOf(true)
}

private val LocalCommands = compositionLocalOf<AnchoredCommands?> { null }

/** Only a first-level command has an icon. Its choices have aligned text
 * and a trailing check. Freeze the source row before the parent recedes. */
@Composable
fun CommandChoiceGroup(title: String, icon: ImageVector, options: List<String>, selected: Int, pick: (Int) -> Unit) {
    val menu = LocalCommands.current
    if (menu == null) {
        options.forEachIndexed { index, label -> CommandChoice(label, selected == index) { pick(index) } }
        return
    }
    var bounds by remember { mutableStateOf(Rect.Zero) }
    GlassPopupItem(
        title, icon = icon, summary = options[selected], showArrow = true,
        modifier = Modifier.onGloballyPositioned { bounds = it.boundsInWindow() }.semantics { role = Role.Button },
        onClick = {
            if (!bounds.isEmpty) menu.choices = ChoicePage(title, icon, options, selected, bounds, pick)
        },
    )
}

private val LocalCommandHost = staticCompositionLocalOf<CommandHost?> { null }

/** A closing child still owns Back until MIUIX reports that its exit has finished. */
internal inline fun dismissCommandLayer(
    visible: Boolean, choicesExpanded: Boolean?, collapseChoices: () -> Unit, dismiss: () -> Unit,
) {
    if (!visible) return
    when (choicesExpanded) {
        true -> collapseChoices()
        false -> Unit
        null -> dismiss()
    }
}

@Composable
internal fun CommandMenuHost(blur: Boolean, content: @Composable () -> Unit) {
    val view = LocalView.current
    val host = remember(view) { CommandHost(view) }
    val menu = host.menu
    val visible = menu?.visible == true
    val native = contextMenuPage(menu != null && blur)
    val recording = if (native == null && menu != null && blur && supportsGlass()) rememberGlassSource() else null
    val source = native?.source ?: recording
    val page = menu?.choices
    val expanded = visible && page?.expanded == true
    val layer = if (source != null && page != null) rememberGlassSource() else null
    val dismissTop = {
        if (menu != null && host.menu === menu) {
            val child = menu.choices
            dismissCommandLayer(menu.visible, child?.expanded, { child?.expanded = false }) {
                menu.visible = false
                menu.dismiss()
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.matchParentSize().glassSource(layer)) {
            Box(Modifier.matchParentSize().glassSource(recording)
                .then(if (visible) Modifier.clearAndSetSemantics {} else Modifier)) {
                CompositionLocalProvider(LocalCommandHost provides host, content = content)
            }
            if (LocalMiuix.current) key(host.transitionId) {
                CommandPopup(visible, expanded, dismissTop, menu, source) {
                    if (menu != null) {
                        // Retain the source while the departing panel still samples it.
                        DisposableEffect(menu) {
                            onDispose { if (!menu.visible) host.release(menu) }
                        }
                        val column = this
                        CompositionLocalProvider(LocalCommands provides menu) { menu.items(column) }
                    }
                }
            }
        }
        if (LocalMiuix.current) key(host.transitionId) {
            val close = { page?.expanded = false }
            val focus = remember { FocusRequester() }
            val input = LocalInputModeManager.current
            GlassSecondaryPopup(
                show = expanded, onDismissRequest = close,
                anchorBounds = page?.anchor ?: Rect.Zero, backdrop = layer?.layer, visuals = commandVisuals(),
                materialAnchor = menu?.trigger,
                onDismissFinished = { if (page != null && !page.expanded && menu?.choices === page) menu.choices = null },
                modifier = Modifier.then(if (expanded) Modifier.semantics {
                    paneTitle = page?.title.orEmpty()
                    dismiss { close(); true }
                } else Modifier.clearAndSetSemantics {}).onPreviewKeyEvent {
                    if (it.key != Key.Escape) false else {
                        if (it.type == KeyEventType.KeyUp) close()
                        true
                    }
                }.focusRequester(focus).focusGroup(),
            ) {
                if (page != null) {
                    GlassPopupItem(page.title, close, icon = page.icon, summary = page.options[page.selected],
                        showArrow = true, arrowRotation = { -90f }, modifier = Modifier.semantics { role = Role.Button })
                    CommandDivider()
                    page.options.forEachIndexed { index, text ->
                        CommandChoice(text, index == page.selected) {
                            close()
                            page.pick(index)
                        }
                    }
                }
            }
            LaunchedEffect(expanded) { if (expanded && input.inputMode == InputMode.Keyboard) focus.requestFocus() }
            // Both popup transitions are precomposed before later pages register Back.
            // Register at opening so the page and its anchor stay put through the exit.
            if (menu != null) OverlayBackHandler(dismissTop)
        }
    }
}

/** Track the real control before the press. The host can start the icon-to-panel
 * transition in the click frame without first inserting a measuring spacer. */
@Composable
fun BoxScope.CommandMenuButton(
    expanded: Boolean, change: (Boolean) -> Unit, label: String, icon: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val host = LocalCommandHost.current
    if (!LocalMiuix.current || host == null || host.view !== LocalView.current) {
        NamedIconButton(label, { change(true) }, icon = icon)
        MaterialCommandMenu(expanded, { change(false) }, content)
        return
    }
    val trigger = rememberGlassPopupAnchor()
    val onChange by rememberUpdatedState(change)
    val items by rememberUpdatedState(content)
    val glyph by rememberUpdatedState(icon)
    // Keep the real anchor ready, but do not allocate a menu and disposal
    // observers for every recycled history or download row merely scrolling by.
    var owned by remember(host, trigger) { mutableStateOf<AnchoredCommands?>(null) }
    NamedIconButton(label, onClick = {
        val menu = owned ?: AnchoredCommands({ onChange(false) }, trigger, { glyph() }) { items() }
            .also { owned = it }
        menu.choices = null
        menu.visible = true
        host.show(menu)
        onChange(true)
    }, modifier = Modifier.glassPopupAnchor(trigger, 24.dp), icon = icon)
    val menu = owned ?: return
    if (expanded) DisposableEffect(menu) {
        onDispose { menu.visible = false }
    }
    // A recycled or removed button has no valid return coordinates.
    DisposableEffect(menu) {
        onDispose { host.release(menu) }
    }
}

@Composable
fun BoxScope.CommandMenu(expanded: Boolean, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val host = LocalCommandHost.current
    if (!LocalMiuix.current || host == null || host.view !== LocalView.current) {
        MaterialCommandMenu(expanded, dismiss, content)
        return
    }
    if (!expanded) return
    val onDismiss by rememberUpdatedState(dismiss)
    val items by rememberUpdatedState(content)
    val menu = remember(host) { AnchoredCommands({ onDismiss() }) { items() } }
    Spacer(Modifier.matchParentSize().onGloballyPositioned {
        val bounds = it.boundsInWindow()
        if (!bounds.isEmpty) {
            menu.anchor = bounds
            menu.visible = true
            host.show(menu)
        }
    })
    DisposableEffect(menu) {
        onDispose { menu.visible = false }
    }
}

/** The sheet release is independent of the two popup levels. */
fun menuSpring(open: Boolean) = GlassMotion.secondaryPopup(open)

@Composable
private fun BoxScope.CommandPopup(
    show: Boolean, stacked: Boolean, dismiss: () -> Unit, menu: AnchoredCommands?, source: GlassSource?,
    content: @Composable ColumnScope.() -> Unit,
) {
    val focus = remember { FocusRequester() }
    val modifier = Modifier.then(if (show && !stacked) Modifier.semantics {
        paneTitle = "选项"
        dismiss { dismiss(); true }
    } else Modifier.clearAndSetSemantics {}).onPreviewKeyEvent {
        if (it.key != Key.Escape) false else {
            if (it.type == KeyEventType.KeyUp && show) dismiss()
            true
        }
    }.focusRequester(focus).focusGroup()
    // Keep the transition composed at rest. A new transition created with
    // show=true would skip its entrance. Only submenu rows use an expanding clip.
    val idle = rememberGlassPopupAnchor()
    val trigger = menu?.trigger
    GlassTransformPopup(
        show = show && trigger != null,
        onDismissRequest = dismiss,
        anchor = trigger ?: idle,
        backdrop = source?.layer, visuals = commandVisuals(),
        anchorContent = {
            Box(Modifier.fillMaxSize().clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
                menu?.glyph?.invoke()
            }
        },
        stacked = stacked,
        modifier = modifier,
        content = content,
    )
    if (menu != null && trigger == null) {
        GlassDropdownPopup(
            show = show, onDismissRequest = dismiss, anchorBounds = menu.anchor,
            backdrop = source?.layer, visuals = commandVisuals(), modifier = modifier, content = content,
        )
    }
    val input = LocalInputModeManager.current
    LaunchedEffect(show, stacked) { if (show && !stacked && input.inputMode == InputMode.Keyboard) focus.requestFocus() }
}
