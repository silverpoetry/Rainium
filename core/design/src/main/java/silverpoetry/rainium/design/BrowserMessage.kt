package silverpoetry.rainium.design

import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import android.os.Build
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.SnackbarDuration as MiuixSnackbarDuration
import top.yukonga.miuix.kmp.basic.SnackbarHost as MiuixSnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState as MiuixSnackbarHostState
import top.yukonga.miuix.kmp.basic.SnackbarResult as MiuixSnackbarResult
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.glass.GlassFloatingToolbar
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults

/** Keep controls on a consistent trailing edge, independent of the message length.
 * A short passive status can still wrap its text. No scrim and no touch-through. */
@Composable
fun BrowserMessage(
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
    dismissAction: (@Composable () -> Unit)? = null,
    announce: Boolean = true,
    separateActions: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    if (!LocalMiuix.current) {
        Snackbar(modifier = modifier, shape = MaterialTheme.shapes.extraLarge,
            action = action, dismissAction = dismissAction, content = content)
        return
    }
    val interactive = action != null || dismissAction != null
    val frame = modifier.widthIn(max = 440.dp).semantics {
        isTraversalGroup = true
        if (announce) liveRegion = LiveRegionMode.Polite
    }.pointerInput(Unit) { detectTapGestures { /* Block taps on the page behind the notice. */ } }
    val body = @Composable {
        BoxWithConstraints {
            val stack = action != null && (separateActions || maxWidth / LocalDensity.current.fontScale < 296.dp)
            val buttons = @Composable {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    action?.invoke()
                    dismissAction?.invoke()
                }
            }
            Column(Modifier.padding(start = 16.dp, end = if (dismissAction == null || stack) 16.dp else 4.dp)) {
                Row(Modifier.heightIn(min = if (interactive) 48.dp else 42.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (leading != null && this@BoxWithConstraints.maxWidth >= 240.dp) leading()
                    Box(Modifier.weight(1f, fill = false)
                        .padding(top = 10.dp, bottom = if (stack) 2.dp else 10.dp)) {
                        ProvideTextStyle(MaterialTheme.typography.bodyMedium, content)
                    }
                    if (interactive && !stack) buttons()
                }
                if (stack) Box(Modifier.align(Alignment.End).padding(bottom = 6.dp)) { buttons() }
            }
        }
    }
    FeedbackSurface(frame, body)
}

/** A notice sits next to the navigation bar. Reuse its material and backdrop,
 * without adding a second shadow on top of the bar or the underlying cards. */
@Composable
fun FeedbackSurface(modifier: Modifier, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val source = LocalGlassSource.current
    if (Build.VERSION.SDK_INT >= 33 && LocalMiuix.current && source != null) {
        CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
            if (LocalLiquidGlass.current) {
                Box(modifier.browserGlass(RoundedCornerShape(24.dp))) { content() }
                return@CompositionLocalProvider
            }
            GlassFloatingToolbar(modifier = modifier, backdrop = source.layer, cornerRadius = 24.dp,
                outSidePadding = PaddingValues(0.dp), material = GlassNavigationBarDefaults.material(),
                fill = colors.surface, shadow = null) {
                // A white page has no detail for the blur. Apply MIUIX's own resting
                // navigation tint to keep the surface distinguishable without a second shadow.
                Box(Modifier.background(GlassNavigationBarDefaults.indicatorColor(), RoundedCornerShape(24.dp))) {
                    content()
                }
            }
        }
    } else {
        val tone = if (colors.surface.luminance() > .5f) .075f else .14f
        Surface(modifier, shape = RoundedCornerShape(24.dp),
            color = colors.onSurface.copy(alpha = tone).compositeOver(colors.surface),
            contentColor = colors.onSurface, content = content)
    }
}

@Composable
fun MessageClose(label: String = "关闭", onClick: () -> Unit) {
    val ink = if (LocalMiuix.current) MaterialTheme.colorScheme.onSurfaceVariant else LocalContentColor.current
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
        Icon(Icons.Outlined.Close, label, Modifier.size(18.dp), tint = ink)
    }
}

@Composable
fun MessageAction(label: String, onClick: () -> Unit, enabled: Boolean = true, prominent: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    if (LocalMiuix.current) {
        MiuixTextButton(text = label, onClick = onClick, enabled = enabled,
            modifier = Modifier.minimumInteractiveComponentSize(),
            minWidth = 64.dp, minHeight = 34.dp, cornerRadius = 20.dp,
            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            textStyle = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            colors = MiuixButtonDefaults.textButtonColors(
                color = if (prominent) colors.onSurface else colors.onSurface.copy(alpha = .09f),
                textColor = if (prominent) colors.surface else colors.onSurface))
    } else TextButton(onClick, enabled = enabled) { Text(label, color = colors.inversePrimary) }
}

/** Real text layout preserves the file extension, including at large font scales.
 * Keep the original text node for speech. The secondary line may wrap. */
@Composable
fun MessageLabel(title: String, detail: String?, content: @Composable ColumnScope.() -> Unit = {}) {
    val ink = LocalContentColor.current
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = ink)
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall,
            color = if (LocalMiuix.current) MaterialTheme.colorScheme.onSurfaceVariant else ink)
        content()
    }
}

/** A published file has one quick action and an optional system chooser. */
@Composable
fun FileMessage(
    title: String, detail: String?, action: String, perform: () -> Unit,
    modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    val ink = MaterialTheme.colorScheme.onSurface
    val secondary = ink.copy(alpha = .78f)
    val frame = modifier.widthIn(max = 332.dp).semantics {
        isTraversalGroup = true
        liveRegion = LiveRegionMode.Polite
    }.pointerInput(Unit) { detectTapGestures { } }
    FeedbackSurface(frame) {
        BoxWithConstraints {
            val stack = maxWidth / LocalDensity.current.fontScale < 250.dp
            val buttons = @Composable {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!stack) VerticalDivider(Modifier.height(16.dp), color = ink.copy(alpha = .14f))
                    if (LocalMiuix.current) {
                        MiuixTextButton(text = action, onClick = perform,
                            modifier = Modifier.minimumInteractiveComponentSize(),
                            minWidth = 48.dp, minHeight = 32.dp, cornerRadius = 16.dp,
                            insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            textStyle = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium),
                            colors = MiuixButtonDefaults.textButtonColors(color = Color.Transparent, textColor = ink))
                    } else TextButton(perform) { Text(action) }
                    trailing?.invoke()
                }
            }
            Column(Modifier.padding(start = 16.dp, end = if (trailing != null) 2.dp else 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
                    if (leading != null) {
                        leading()
                        Spacer(Modifier.width(8.dp))
                    }
                    Column(Modifier.weight(1f, fill = false).padding(end = 12.dp,
                        top = if (stack) 12.dp else 5.dp, bottom = if (stack) 0.dp else 5.dp)
                        .semantics(mergeDescendants = true) {}) {
                        Text(title, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
                            style = MaterialTheme.typography.bodyMedium, fontSize = 14.sp,
                            lineHeight = 19.sp, fontWeight = FontWeight.Normal)
                        if (detail != null) Text(detail, color = secondary,
                            style = MaterialTheme.typography.bodySmall, fontSize = 12.sp, lineHeight = 16.sp)
                    }
                    if (!stack) buttons()
                }
                if (stack) Box(Modifier.align(Alignment.End)) { buttons() }
            }
        }
    }
}

/** MIUIX handles entry, swipe and the accessibility-adjusted timeout. The host's
 * content slot keeps a structured filename instead of measuring glyphs by hand. */
@Composable
fun MiuixActionMessage(
    message: String, detail: String?, action: String?, durationMillis: Long, modifier: Modifier,
    onAction: () -> Unit, onDismiss: () -> Unit, leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) = key(message, detail, action, durationMillis) {
    TimedMessage(message, action, durationMillis, modifier, onAction, onDismiss) { frame, perform ->
        if (action == null) {
            BrowserMessage(frame.padding(horizontal = 12.dp, vertical = 6.dp)) { Text(message) }
        } else FileMessage(detail ?: message, if (detail != null) message else null, action, perform,
            modifier = frame.padding(horizontal = 12.dp, vertical = 6.dp), leading = leading, trailing = trailing)
    }
}

@Composable
private fun TimedMessage(
    message: String, action: String?, durationMillis: Long, modifier: Modifier,
    onAction: () -> Unit, onDismiss: () -> Unit,
    content: @Composable (Modifier, () -> Unit) -> Unit,
) {
    val host = remember { MiuixSnackbarHostState() }
    val removed = remember { CompletableDeferred<Unit>() }
    val perform by rememberUpdatedState(onAction)
    val dismissed by rememberUpdatedState(onDismiss)
    val scope = rememberCoroutineScope()
    LaunchedEffect(host) {
        when (host.showSnackbar(message, action, duration = MiuixSnackbarDuration.Custom(durationMillis))) {
            MiuixSnackbarResult.ActionPerformed -> perform()
            MiuixSnackbarResult.Dismissed -> {
                // showSnackbar returns when the exit starts. Keep its host until it finishes.
                removed.await()
                dismissed()
            }
        }
    }
    MiuixSnackbarHost(host, modifier = modifier) { data ->
        DisposableEffect(data) { onDispose { removed.complete(Unit) } }
        content(Modifier.semantics { dismiss { scope.launch { data.dismiss() }; true } }) {
            scope.launch { data.performAction() }
        }
    }
}

/** Each operation owns its timeout and optional undo. Repeating the same text
 * creates a new entry. An old exit callback cannot clear its replacement. */
@Stable
class PageFeedback {
    private class Entry(val text: String, val action: String?, val perform: () -> Unit)
    private var current by mutableStateOf<Entry?>(null)

    fun show(text: String, action: String? = null, perform: () -> Unit = {}) {
        current = if (text.isBlank()) null else Entry(text, action, perform)
    }

    fun clear() { current = null }

    /** Use when the page already provides a separate glass source, e.g. the library pager. */
    @Composable
    fun Notice(modifier: Modifier) {
        val entry = current ?: return
        key(entry) {
            TimedMessage(entry.text, entry.action, if (entry.action == null) 3_000L else 6_500L, modifier,
                onAction = {
                    if (current === entry) {
                        clear()
                        entry.perform()
                    }
                }, onDismiss = { if (current === entry) clear() }) { frame, perform ->
                val action: (@Composable () -> Unit)? = entry.action?.let { { MessageAction(it, perform) } }
                BrowserMessage(frame, action = action) { Text(entry.text) }
            }
        }
    }

    /** The result is a sibling of the page, never a row or part of its own blur input.
     * With no message the page has no extra recording layer or running timer. */
    @Composable
    fun Host(modifier: Modifier, content: @Composable (Modifier) -> Unit) {
        val source = if (current != null && feedbackGlassEnabled()) rememberGlassSource() else null
        Box(modifier, propagateMinConstraints = true) {
            content(Modifier.glassSource(source))
            if (current != null) {
                Box(Modifier.matchParentSize().safeDrawingPadding().imePadding()
                    .padding(horizontal = 16.dp, vertical = 24.dp), contentAlignment = Alignment.BottomCenter) {
                    CompositionLocalProvider(LocalGlassSource provides source) {
                        Notice(Modifier)
                    }
                }
            }
        }
    }
}
