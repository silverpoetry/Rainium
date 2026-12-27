package silverpoetry.rainium.window

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import silverpoetry.rainium.browser.BrowserWindow
import silverpoetry.rainium.browser.FindProgress
import silverpoetry.rainium.browser.PageReading
import silverpoetry.rainium.design.ClearFieldButton
import silverpoetry.rainium.design.LocalGlassSource
import silverpoetry.rainium.design.browserGlass

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FindOnPage(browser: BrowserWindow, wide: Boolean, dismiss: () -> Unit) {
    BackHandler(onBack = dismiss)
    var query by remember(browser) { mutableStateOf("") }
    var submitted by remember(browser) { mutableStateOf("") }
    var progress by remember(browser) { mutableStateOf<FindProgress?>(null) }
    var error by remember(browser) { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    val imeTarget = WindowInsets.imeAnimationTarget
    val keyboard = androidx.compose.ui.platform.LocalConfiguration.current.keyboard
    var placed by remember(wide, keyboard) {
        mutableStateOf(wide || keyboard == android.content.res.Configuration.KEYBOARD_QWERTY)
    }
    val message = when {
        error -> "无法查找"
        progress?.complete != true -> ""
        progress?.total == 0 -> "无结果"
        else -> "${progress?.current}/${progress?.total}"
    }
    fun changeQuery(text: String) {
        query = PageReading.truncate(text)
        submitted = ""
        error = false
        progress = null
    }
    fun search(forward: Boolean) {
        if (!PageReading.accepts(query)) return
        val request = query
        submitted = request
        error = !browser.findOnPage(request, forward) {
            if (query == request) progress = it
        }
    }
    DisposableEffect(browser) { onDispose { browser.finishFind() } }
    LaunchedEffect(query, browser) {
        if (query.isBlank()) {
            browser.finishFind()
            submitted = ""
        } else {
            delay(160)
            if (submitted != query) search(true)
        }
    }
    // On phones, keep the first match visible and follow the keyboard. Tablets
    // reuse the address row so the page remains selectable under the editor.
    Box(Modifier.fillMaxSize().safeDrawingPadding(),
        contentAlignment = if (wide) Alignment.TopCenter else Alignment.BottomCenter) {
        val info = progress
        if (info != null && info.markers.isNotEmpty()) {
            val accent = MaterialTheme.colorScheme.primary
            Canvas(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(5.dp)) {
                info.markers.forEachIndexed { index, y ->
                    val active = index + 1 == info.current
                    drawRect(if (active) accent else accent.copy(alpha = .55f),
                        topLeft = androidx.compose.ui.geometry.Offset(0f, size.height * y),
                        size = androidx.compose.ui.geometry.Size(size.width, if (active) 5.dp.toPx() else 2.dp.toPx()))
                }
            }
        }
        val colors = MaterialTheme.colorScheme
        val shape = RoundedCornerShape(26.dp)
        val glass = LocalGlassSource.current != null
        // Only the bar owns the material. The editor must keep its input
        // connection when the first underlying frame arrives or the IME moves.
        BoxWithConstraints(Modifier.widthIn(max = 620.dp).fillMaxWidth()
            .graphicsLayer { alpha = if (placed) 1f else 0f }
            .padding(horizontal = 10.dp, vertical = if (wide) 2.dp else 8.dp)
            .browserGlass(shape, popup = false)
            .background(if (glass) Color.Transparent else colors.surfaceContainerHigh, shape)
            .semantics { paneTitle = "页内查找" }) {
            val stacked = maxWidth < 336.dp || (!wide && LocalDensity.current.fontScale > 1.3f)
            val canStep = PageReading.accepts(query) && !(info?.complete == true && info.total == 0)
            val editor: @Composable (Modifier) -> Unit = { modifier ->
                BasicTextField(query, ::changeQuery,
                    modifier.focusRequester(focus).semantics { contentDescription = "页内查找" },
                    singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search(true) }),
                    decorationBox = { input ->
                        Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (query.isEmpty()) {
                                Icon(Icons.Outlined.Search, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
                                Spacer(Modifier.width(8.dp))
                            }
                            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (query.isEmpty()) Text("页内查找", color = colors.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                input()
                            }
                            if (query.isNotEmpty()) ClearFieldButton("清除查找内容") {
                                changeQuery("")
                                focus.requestFocus()
                            }
                        }
                    })
            }
            val controls: @Composable RowScope.() -> Unit = {
                Text(message, color = colors.onSurface, style = MaterialTheme.typography.labelMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 82.dp).semantics { liveRegion = LiveRegionMode.Polite })
                if (stacked) Spacer(Modifier.weight(1f))
                else VerticalDivider(Modifier.padding(start = 8.dp).height(18.dp), color = colors.outlineVariant)
                IconButton({ search(false) }, enabled = canStep) { Icon(Icons.Outlined.ExpandLess, "上一处") }
                IconButton({ search(true) }, enabled = canStep) { Icon(Icons.Outlined.ExpandMore, "下一处") }
                IconButton(dismiss) { Icon(Icons.Outlined.Close, "结束查找", Modifier.size(21.dp)) }
            }
            CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
                val row = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp)
                if (stacked) Column {
                    Row(row) { editor(Modifier.weight(1f)) }
                    Row(row, verticalAlignment = Alignment.CenterVertically, content = controls)
                } else Row(row.heightIn(min = if (wide) 48.dp else 54.dp), verticalAlignment = Alignment.CenterVertically) {
                    editor(Modifier.weight(1f))
                    controls()
                }
            }
        }
    }
    LaunchedEffect(focus) { focus.requestFocus() }
    // Establish the input connection immediately. Draw once at the final keyboard edge,
    // with a bounded fallback for floating keyboards that don't consume any inset.
    LaunchedEffect(wide, keyboard) {
        if (!placed) {
            withTimeoutOrNull(320) {
                snapshotFlow { ime.getBottom(density) to imeTarget.getBottom(density) }
                    .first { (bottom, target) -> bottom > 0 && bottom == target }
            }
            placed = true
        }
    }
}
