package silverpoetry.rainium.window

import silverpoetry.rainium.design.scrollSemantics
import silverpoetry.rainium.design.BrowserField
import silverpoetry.rainium.design.BrowserDialog
import android.graphics.Bitmap
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import silverpoetry.rainium.documents.DocumentKind
import silverpoetry.rainium.documents.DocumentReader
import kotlin.math.min

@RequiresApi(29)
@Composable
internal fun ColumnScope.DocumentPages(reader: DocumentReader, count: Int, kind: DocumentKind, retry: () -> Unit) {
    val pager = rememberPagerState(pageCount = { count })
    val scope = rememberCoroutineScope()
    val current = pager.settledPage
    // Keep decoding and zoom on the landed page. A rapid second tap should advance
    // from the pending destination, and the reverse arrow should already work.
    val target = pager.targetPage
    var choose by remember { mutableStateOf(false) }
    val zoom = remember(current) { mutableFloatStateOf(1f) }
    // Only the transition between fitted and zoomed changes the gesture owner.
    val fitted by remember(zoom) { derivedStateOf { zoom.floatValue <= 1f } }
    val atLimit by remember(zoom) { derivedStateOf { zoom.floatValue >= 5f } }

    fun go(index: Int) {
        if (index in 0 until count) scope.launch {
            if (kotlin.math.abs(index - current) > 2) pager.scrollToPage(index)
            else pager.animateScrollToPage(index, animationSpec = BrowserMotion.step())
        }
    }

    HorizontalPager(pager, modifier = Modifier.scrollSemantics(pager).fillMaxWidth().weight(1f)
        .background(MaterialTheme.colorScheme.surfaceContainer),
        userScrollEnabled = fitted && count > 1, pageSpacing = 12.dp) { index ->
        val label = if (kind == DocumentKind.PDF) "第 " + (index + 1) + " 页，共 $count 页" else "图片"
        val inactive = remember(index) { mutableFloatStateOf(1f) }
        DocumentPage(reader, index, label, if (index == current) zoom else inactive, retry)
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        if (count > 1) {
            IconButton(onClick = { go(pager.targetPage - 1) }, enabled = target > 0) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "上一页")
            }
            TextButton(onClick = { choose = true }) { Text((target + 1).toString() + " / " + count) }
            IconButton(onClick = { go(pager.targetPage + 1) }, enabled = target < count - 1) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "下一页")
            }
            Spacer(Modifier.widthIn(max = 56.dp).weight(1f, fill = false))
        }
        IconButton(onClick = { zoom.floatValue = (zoom.floatValue / 1.5f).coerceAtLeast(1f) }, enabled = !fitted) {
            Icon(Icons.Outlined.ZoomOut, "缩小")
        }
        IconButton(onClick = { zoom.floatValue = 1f }) { Icon(Icons.Outlined.FitScreen, "适合屏幕") }
        IconButton(onClick = { zoom.floatValue = (zoom.floatValue * 1.5f).coerceAtMost(5f) }, enabled = !atLimit) {
            Icon(Icons.Outlined.ZoomIn, "放大")
        }
    }
    if (choose) {
        var entry by remember { mutableStateOf("") }
        val value = entry.toIntOrNull()?.takeIf { it in 1..count }
        BrowserDialog(onDismissRequest = { choose = false }, title = { Text("跳转到页码") },
            text = { BrowserField(entry, { entry = it.filter(Char::isDigit).take(5) }, Modifier.fillMaxWidth(),
                label = "1 到 $count", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true) },
            confirmButton = { Action(enabled = value != null, onClick = {
                value?.let { go(it - 1) }
                choose = false
            }) { Text("跳转") } },
            dismissButton = { Action(onClick = { choose = false }) { Text("取消") } })
    }
}

@RequiresApi(29)
@Composable
private fun DocumentPage(reader: DocumentReader, index: Int, description: String,
                         zoomState: MutableFloatState, retry: () -> Unit) {
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var frame by remember(reader, index) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(reader, index) { mutableStateOf(false) }
    var translation by remember(viewport, index, zoomState) { mutableStateOf(Offset.Zero) }
    var scale by zoomState
    val fit by remember(zoomState) { derivedStateOf { scale <= 1f } }
    LaunchedEffect(fit) { if (fit) translation = Offset.Zero }
    val quality by remember(zoomState) {
        derivedStateOf { when {
            scale > 2.5f -> 3f
            scale > 1.25f -> 2f
            else -> 1f
        } }
    }
    LaunchedEffect(reader, index, viewport, quality) {
        val edge = maxOf(viewport.height, viewport.width)
        if (edge <= 0) return@LaunchedEffect
        if (frame != null) delay(150)
        try {
            frame = reader.render(index, edge, quality)
            failed = false
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        }
    }

    fun clamp(offset: Offset, zoom: Float): Offset {
        val picture = frame ?: return Offset.Zero
        val ratio = min(viewport.width.toFloat() / picture.width, viewport.height.toFloat() / picture.height) * zoom
        val x = ((picture.width * ratio - viewport.width) / 2f).coerceAtLeast(0f)
        val y = ((picture.height * ratio - viewport.height) / 2f).coerceAtLeast(0f)
        return Offset(offset.x.coerceIn(-x, x), offset.y.coerceIn(-y, y))
    }
    val transform = rememberTransformableState { zoom, pan, _ ->
        val target = (scale * zoom).coerceIn(1f, 5f)
        translation = clamp(translation * (target / scale) + pan, target)
        scale = target
    }
    Box(Modifier.fillMaxSize().clipToBounds().onSizeChanged { viewport = it }
        .transformable(transform, canPan = { scale > 1f })
        .pointerInput(index, viewport, zoomState) {
            detectTapGestures(onDoubleTap = { point ->
                val target = if (scale > 1f) 1f else 2f
                scale = target
                translation = clamp((Offset(size.width / 2f, size.height / 2f) - point) * target, target)
            })
        }, contentAlignment = Alignment.Center) {
        val bitmap = frame
        when {
            failed -> DocumentProblem("此页无法显示，请重新打开文件。", "重试", retry)
            bitmap == null -> DocumentWaiting()
            else -> Image(bitmap.asImageBitmap(), description, Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale
                scaleY = scale
                val pan = clamp(translation, scale)
                translationX = pan.x
                translationY = pan.y
            }, contentScale = ContentScale.Fit)
        }
    }
}
