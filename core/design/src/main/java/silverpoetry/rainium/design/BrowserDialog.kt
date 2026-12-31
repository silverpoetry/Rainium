package silverpoetry.rainium.design

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import android.view.WindowManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.window.DialogWindowProvider
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonDefaults
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy

/**
 * Shared modal layout. One scroll owner per body. Keep actions reachable with the IME,
 * constrain long page titles independently, and let large text wrap onto another line.
 * Protected prompts retain a separate secure window, including throughout dismissal.
 */
@Composable
fun BrowserDialog(
    onDismissRequest: () -> Unit,
    confirmButton: (@Composable DialogActionScope.() -> Unit)? = null,
    dismissButton: (@Composable DialogActionScope.() -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: @Composable () -> Unit,
    text: (@Composable () -> Unit)? = null,
    bodyScrolls: Boolean = false,
    secure: Boolean = false,
) {
    BrowserModal(onDismissRequest, secure = secure, blur = false) { compact, width, height ->
        val colors = MaterialTheme.colorScheme
        val type = MaterialTheme.typography
        val miuix = LocalMiuix.current
        val pad = when {
            compact || width < 360.dp -> 18.dp
            miuix -> 22.dp
            else -> 24.dp
        }
        val cap = (height * .24f).coerceIn(44.dp, 116.dp)
        val columns = if (miuix && width / LocalDensity.current.fontScale < 308.dp) 1 else 2
        val hasActions = confirmButton != null || dismissButton != null
        Column(Modifier.fillMaxWidth().padding(top = if (compact) 12.dp else 22.dp, bottom = if (compact) 8.dp else if (miuix) 20.dp else 14.dp)) {
            if (!hasActions) {
                BrowserPanelHeader(onClose = rememberDialogClose(onDismissRequest)) {
                    if (icon == null) title()
                    else Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) { icon(); title() }
                }
            } else Row(
                Modifier.fillMaxWidth().padding(horizontal = pad).heightIn(max = cap)
                    .browserVerticalScroll(rememberScrollState()).semantics { heading() },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp, if (miuix) Alignment.CenterHorizontally else Alignment.Start),
            ) {
                if (icon != null) CompositionLocalProvider(LocalContentColor provides if (miuix) colors.onSurface else colors.primary) { icon() }
                ProvideTextStyle(type.titleLarge.copy(color = colors.onSurface, fontSize = if (miuix) 19.sp else if (compact) 20.sp else 22.sp,
                    textAlign = if (miuix) TextAlign.Center else TextAlign.Start, lineHeight = 27.sp,
                    fontWeight = if (miuix) FontWeight.SemiBold else FontWeight.Medium)) { title() }
            }
            if (text != null) {
                Spacer(Modifier.height(if (compact) 8.dp else 16.dp))
                Box(Modifier.fillMaxWidth().weight(1f, fill = false).padding(horizontal = pad)
                    .then(if (bodyScrolls) Modifier else Modifier.browserVerticalScroll(rememberScrollState()))) {
                    CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) {
                        ProvideTextStyle(type.bodyMedium.copy(fontSize = 15.sp, lineHeight = 22.sp)) { text() }
                    }
                }
            }
            if (!hasActions) return@Column
            Spacer(Modifier.height(if (compact) 6.dp else if (miuix) 22.dp else 16.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = if (miuix) 18.dp else pad - 6.dp),
                horizontalArrangement = Arrangement.spacedBy(if (miuix) 12.dp else 8.dp, Alignment.End),
                maxItemsInEachRow = columns,
                itemVerticalAlignment = Alignment.CenterVertically,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val width = if (miuix) Modifier.weight(1f) else Modifier
                dismissButton?.invoke(DialogActionScope(width, false))
                confirmButton?.invoke(DialogActionScope(width, true))
            }
        }
    }
}

@Composable
fun BrowserPanelHeader(onClose: () -> Unit, title: @Composable () -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center) {
        Box(Modifier.padding(horizontal = 52.dp).semantics { heading() }) {
            ProvideTextStyle(MaterialTheme.typography.titleLarge.copy(
                color = ink, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
            ), content = title)
        }
        IconButton(onClick = onClose, modifier = Modifier.align(Alignment.CenterStart)) {
            Icon(Icons.Outlined.Close, contentDescription = "关闭", tint = ink)
        }
    }
}

/** Full picker bodies use the same inset, palette and secure-window policy as
 * other prompts. The dimensions are the available window before content. */
@Composable
fun BrowserModal(
    onDismissRequest: () -> Unit, secure: Boolean = false, maxBodyWidth: Dp = 448.dp, blur: Boolean = true,
    content: @Composable (compact: Boolean, width: Dp, height: Dp) -> Unit,
) {
    val outside by rememberUpdatedState(onDismissRequest)
    if (LocalMiuix.current && !secure) {
        GlassModal(onDismissRequest, maxBodyWidth, blur, content)
        return
    }
    val miuix = LocalMiuix.current
    val visibility = remember { MutableTransitionState(false).apply { targetState = true } }
    var finishing by remember { mutableStateOf<(() -> Unit)?>(null) }
    val close = remember(visibility) {
        { action: () -> Unit ->
            if (finishing == null) {
                finishing = action
                visibility.targetState = false
            }
        }
    }
    Dialog(
        onDismissRequest = { if (miuix) outside() else close { outside() } },
        properties = DialogProperties(
            usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
            securePolicy = if (secure) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit,
        ),
    ) {
        if (LocalMiuix.current) {
            // HTTP credentials stay in their own secure window. Its framework transition
            // and dim must not run underneath the library animation.
            val window = (LocalView.current.parent as? DialogWindowProvider)?.window
            DisposableEffect(window) {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                window?.setWindowAnimations(0)
                onDispose { }
            }
            BrowserOverlayHost(blur = false) { GlassModal(onDismissRequest, maxBodyWidth, false, content) }
        } else {
            val window = (LocalView.current.parent as? DialogWindowProvider)?.window
            DisposableEffect(window) {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                window?.setWindowAnimations(0)
                onDispose { }
            }
            val progress by rememberTransition(visibility, label = "Dialog").animateFloat(
                transitionSpec = { tween(200) }, label = "Dialog visibility",
            ) { if (it) 1f else 0f }
            LaunchedEffect(visibility.isIdle, finishing) {
                if (visibility.isIdle && !visibility.currentState) {
                    finishing?.let { action ->
                        action()
                        finishing = null
                        visibility.targetState = true
                    }
                }
            }
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.matchParentSize().graphicsLayer { alpha = .32f * progress }
                    .background(MaterialTheme.colorScheme.scrim)
                    .pointerInput(Unit) { detectTapGestures { close { outside() } } })
                BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
                    val compact = maxHeight < 380.dp
                    val gutter = if (maxWidth < 360.dp) 16.dp else 22.dp
                    Surface(
                        modifier = Modifier.padding(horizontal = gutter, vertical = if (compact) 8.dp else 20.dp)
                            .widthIn(max = maxBodyWidth).fillMaxWidth().graphicsLayer {
                                alpha = progress
                                translationY = 16.dp.toPx() * (1f - progress)
                            },
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = MaterialTheme.shapes.extraLarge,
                    ) {
                        CompositionLocalProvider(LocalModalClose provides close) {
                            content(compact, maxWidth.coerceAtMost(maxBodyWidth), maxHeight)
                        }
                    }
                }
            }
        }
    }
}

// The unblurred fallback still needs a distinct plane above a dimmed dark list.
@Composable
internal fun modalSurfaceColor() = with(MaterialTheme.colorScheme) {
    if (surface.luminance() < .5f) surfaceContainerHigh else surfaceContainerLowest
}

private val LocalModalClose = compositionLocalOf<((() -> Unit) -> Unit)?> { null }

@Composable
fun rememberDialogClose(onClose: () -> Unit): () -> Unit {
    val close = LocalModalClose.current
    val latest by rememberUpdatedState(onClose)
    return remember(close) { { if (close == null) latest() else close { latest() } } }
}

@Composable
private fun GlassModal(
    onDismissRequest: () -> Unit, maxBodyWidth: Dp, blur: Boolean,
    content: @Composable (Boolean, Dp, Dp) -> Unit,
) {
    val outside by rememberUpdatedState(onDismissRequest)
    var finishing by remember { mutableStateOf<(() -> Unit)?>(null) }
    val close = remember { { action: () -> Unit -> if (finishing == null) finishing = action } }
    GuardOverlayExit(finishing != null)
    GlassDialog(
        show = finishing == null, onDismissRequest = { close { outside() } },
        onDismissFinished = {
            val action = finishing
            finishing = null
            action?.invoke()
        },
        // Confirmations must stay opaque even over extension windows and SurfaceViews.
        backdrop = overlayBackdrop(sample = blur), renderInRootScaffold = false,
        maxWidth = maxBodyWidth, insideMargin = DpSize.Zero,
        containerColor = modalSurfaceColor(),
    ) {
        CompositionLocalProvider(LocalModalClose provides close, LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            PanelBackdrop {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    content(maxHeight < 380.dp, maxWidth, maxHeight)
                }
            }
        }
    }
}

/** The positive slot can also be the only way out of a picker or information panel.
 * Only explicit primary actions get emphasis. Closing and navigating stay neutral. */
class DialogActionScope internal constructor(private val width: Modifier, private val positive: Boolean) {
    @Composable
    fun Action(
        onClick: () -> Unit,
        enabled: Boolean = true,
        prominent: Boolean = false,
        destructive: Boolean = false,
        closeOnClick: Boolean = false,
        content: @Composable () -> Unit,
    ) {
        val theme = MaterialTheme.colorScheme
        val submit = if (!positive || closeOnClick) rememberDialogClose(onClick) else onClick
        if (!LocalMiuix.current) {
            if (prominent) Button(submit, enabled = enabled) { content() }
            else TextButton(submit, enabled = enabled,
                colors = ButtonDefaults.textButtonColors(contentColor = if (destructive) theme.error else theme.onSurface)) {
                content()
            }
            return
        }
        val role = when {
            destructive -> GlassDialogButtonRole.Destructive
            positive && prominent -> GlassDialogButtonRole.Primary
            else -> GlassDialogButtonRole.Normal
        }
        val colors = GlassDialogButtonDefaults.buttonColors(role)
        GlassDialogButton(
            // Confirmation may validate fields or start async work without dismissing.
            onClick = submit,
            enabled = enabled, modifier = width,
            role = role, colors = colors, insideMargin = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
        ) {
            val ink = if (enabled) colors.contentColor else colors.disabledContentColor
            CompositionLocalProvider(LocalContentColor provides ink) {
                ProvideTextStyle(MaterialTheme.typography.titleMedium.copy(
                    fontSize = 16.sp, lineHeight = 22.sp, textAlign = TextAlign.Center), content)
            }
        }
    }
}
