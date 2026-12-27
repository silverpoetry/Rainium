package silverpoetry.rainium.window

import android.graphics.Typeface
import android.view.Gravity
import android.widget.TextView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.shape.RoundedCornerShape
import silverpoetry.rainium.browser.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import silverpoetry.rainium.design.R as Icons
import silverpoetry.rainium.design.LocalMiuix
import silverpoetry.rainium.design.FloatingSurface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.clip
import kotlin.math.sin
import kotlin.random.Random

@Composable
internal fun LocalHome(privateMode: Boolean, search: () -> Unit,
    layout: HomeLayout, active: Boolean, customize: (() -> HomeEditSession?)?, navigate: (String) -> Unit,
    picture: android.graphics.Bitmap?, restorableTabs: Int, editingAddress: Boolean,
    onSearchPosition: (Rect) -> Unit, kind: ToolbarKind, editing: HomeEditCommands?, pins: HomePins?,
    scan: (() -> Unit)?, moveSite: (Int, Int) -> Unit, resume: () -> Unit) {
    val editor = editing?.session
    val night = privateMode || isSystemInDarkTheme()
    val allowEdit = editor == null && !privateMode && !editingAddress && customize != null
    val edit: (() -> Unit)? = if (allowEdit) ({ customize.invoke() }) else null
    val currentEdit = androidx.compose.runtime.rememberUpdatedState(edit)
    var viewport by remember { mutableStateOf(Rect.Zero) }
    var clock by remember { mutableStateOf(Rect.Zero) }
    // Keep this ancestor attached for the whole pointer stream. Replacing the
    // parent's input modifier on mode change cancels drags already in its subtree.
    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { viewport = it.boundsInRoot() }.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            if (currentEdit.value == null) return@awaitEachGesture
            if (awaitLongPressOrCancellation(down.id) != null) currentEdit.value?.invoke()
        }
    }) {
        val width = minOf(564.dp, maxWidth - 40.dp)
        val compact = maxHeight < 370.dp
        val wide = maxWidth > maxHeight
        val style = editor?.framing ?: layout.style
        val background = if (privateMode) null else editor?.framingImage ?: picture
        val canResume = restorableTabs > 0 && maxHeight >= 290.dp
        val topBar = kind == ToolbarKind.TABLET
        val stacked = maxWidth < 586.dp
        // Reserve the same space before and after a long press, so the picked
        // widget stays under the finger when the editing controls appear.
        val controlsHeight = when {
            !topBar || privateMode || customize == null -> 0.dp
            stacked -> 120.dp
            else -> 76.dp
        }
        val top = if (compact || wide) 60.dp else (maxHeight * .19f).coerceAtLeast(68.dp)
        val emptySites = layout.sites.isEmpty() && !privateMode && HomeBlock.SITES !in layout.hidden &&
            (pins != null || editor != null)
        var adding by remember(pins, emptySites) { mutableStateOf(false) }
        if (adding && pins != null) {
            SiteEditor(layout, null, { updated, image ->
                val site = updated.sites.single()
                pins.pin(site, image)
                adding = false
            }, { adding = false })
        }
        val blocks = if (emptySites) layout.order.filterNot { it in layout.hidden } else layout.visible(privateMode)
        HomeCanvas(Modifier.align(Alignment.TopCenter)
            .padding(bottom = controlsHeight)
            .fillMaxSize(), blocks, layout, kind, top, style.spacing.dp,
            if (canResume) (100.dp - controlsHeight).coerceAtLeast(0.dp) else 0.dp,
            editor?.takeIf { it.framing == null }, customize.takeIf { allowEdit }) { block, gridViewport ->
                when (block) {
                    HomeBlock.CLOCK -> {
                        val tone = remember(background, style, viewport, clock) {
                            clockContrast(background, style, viewport, clock)
                        }
                        Column(Modifier.fillMaxWidth().onGloballyPositioned {
                            if (background != null && editor?.dragging == null) clock = it.boundsInRoot()
                        }, horizontalAlignment = Alignment.CenterHorizontally) {
                            // The canvas scrolls on short windows. Only actual text width can
                            // constrain the requested size, never landscape orientation.
                            HomeClock(style.face, style.clockSize.toFloat(), tone.ink, !compact, active)
                        }
                    }
                    HomeBlock.SEARCH -> Box(Modifier.onGloballyPositioned { if (!editingAddress) onSearchPosition(Rect(it.positionInRoot(), it.size.toSize())) }
                        .alpha(if (editingAddress) 0f else 1f)) {
                        HomeSearch(privateMode, search.takeIf { editor == null }, edit, scan, width)
                    }
                    HomeBlock.SITES -> if (emptySites) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            HomeCapsule(Modifier, privateMode = false) {
                                Row(Modifier.clickable(enabled = editor?.canAdjust != false,
                                    role = androidx.compose.ui.semantics.Role.Button) {
                                    if (editor == null) adding = true else editor.editing = -1
                                }.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Icon(painterResource(Icons.drawable.ic_add), null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("添加网站", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    } else SiteGrid(layout, navigate, when {
                            editor != null && !editor.busy && editor.framing == null -> editor::editTile
                            allowEdit -> moveSite
                            else -> null
                        }, editor?.pictures.orEmpty(), editor, gridViewport)
                }
        }
        if (editor?.framing != null) WallpaperPan(editor, background)
        if (editing != null) {
            if (topBar) TabletHomeEditor(editing, stacked, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp))
            else HomeEditHeader(editing, Modifier.align(Alignment.TopCenter).padding(top = 6.dp))
        }
        if (edit != null) {
            val position = if (topBar) Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 16.dp)
                else Modifier.align(Alignment.TopEnd).padding(end = 12.dp, top = 6.dp)
            HomeCapsule(position, privateMode = false) {
                IconButton(onClick = edit, modifier = Modifier.size(48.dp)) {
                    Icon(painterResource(R.drawable.ic_edit), "自定义主页", Modifier.size(20.dp))
                }
            }
        }
        if (editor == null && canResume && !editingAddress) {
            HomeCapsule(Modifier.align(Alignment.BottomCenter).padding(start = 20.dp,
                end = if (topBar && edit != null && maxWidth < 600.dp) 80.dp else 20.dp, bottom = 16.dp)
                .widthIn(max = 440.dp), privateMode = false) {
                Row(Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = resume)
                    .heightIn(min = 48.dp).padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("恢复上次的 ${restorableTabs} 个标签页", Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Icon(painterResource(Icons.drawable.ic_arrow), null, Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun HomeCapsule(modifier: Modifier, privateMode: Boolean, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    if (LocalMiuix.current) {
        FloatingSurface(modifier, if (privateMode) colors.surfaceContainerHigh else colors.surface) {
            CompositionLocalProvider(LocalContentColor provides if (privateMode) PrivateBarInk else colors.onSurface) {
                Box(Modifier.clip(CircleShape), contentAlignment = Alignment.Center) { content() }
            }
        }
    } else Surface(modifier, shape = CircleShape, shadowElevation = 2.dp,
        color = if (privateMode) colors.surfaceContainer else Color.White.copy(alpha = .96f),
        contentColor = if (privateMode) PrivateBarInk else Color(0xFF425467), content = content)
}

@Composable
private fun HomeSearch(
    privateMode: Boolean, search: (() -> Unit)?, edit: (() -> Unit)?, scan: (() -> Unit)?, width: androidx.compose.ui.unit.Dp,
) {
    val font = MaterialTheme.typography.bodyLarge
    val space = width - 62.dp - if (scan != null) 60.dp else 0.dp
    val full = if (privateMode) "无痕搜索或输入网址" else "输入关键词或网址"
    val fits = with(androidx.compose.ui.platform.LocalDensity.current) {
        (space / (font.fontSize.toDp() + 1.dp)).toInt()
    }
    val prompt = when {
        fits >= full.length -> full
        privateMode -> "无痕搜索"
        fits >= 7 -> "搜索或输入网址"
        fits >= 5 -> "搜索网页"
        else -> "搜索"
    }
    val height = if (LocalMiuix.current) 54.dp else 58.dp
    HomeCapsule(Modifier.fillMaxWidth(), privateMode) {
        Row(Modifier.fillMaxWidth().heightIn(min = height).clickable(enabled = search != null) { search?.invoke() }
            .then(if (edit == null) Modifier else Modifier.semantics {
                onLongClick("编辑主页") { edit(); true }
            }).padding(start = 20.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(painterResource(Icons.drawable.ic_search), null)
            Text(prompt, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = font)
            if (scan != null) IconButton(onClick = scan) {
                Icon(painterResource(R.drawable.ic_scan), "扫一扫")
            }
        }
    }
}

@Composable
private fun HomeClock(face: ClockFace, size: Float, ink: Color, showDate: Boolean, active: Boolean) {
    val context = LocalContext.current
    // A single, minute-resolution subscription owns both fields. Keep the line
    // box mounted while covered and read the wall clock on the first frame back.
    fun currentMinute() = LocalDateTime.now().withSecond(0).withNano(0)
    var now by remember(active) { mutableStateOf(currentMinute()) }
    if (active) DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { now = currentMinute() }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_TIME_TICK)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    val time = remember { DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT) }
    Clock(face, size, ink, now.format(time))
    if (showDate) {
        val format = remember { DateTimeFormatter.ofPattern("M月d日  EEEE", Locale.SIMPLIFIED_CHINESE) }
        val day = now.toLocalDate()
        Text(remember(day) { day.format(format) }, color = ink, style = MaterialTheme.typography.titleMedium.copy(
            shadow = if (ink == Color.White) Shadow(Color(0x70081522), Offset(0f, 1f), 3f) else null))
    }
}

@Composable
private fun Clock(face: ClockFace, size: Float, ink: Color, value: String) {
    // TextView auto-sizing can change wrap-content height after a remeasure.
    // Reserve the same line box before and after the saved style is loaded.
    val lineHeight = with(androidx.compose.ui.platform.LocalDensity.current) { (size * 1.22f).sp.toDp() }
    AndroidView(modifier = Modifier.fillMaxWidth().height(lineHeight), factory = { context ->
        TextView(context).apply {
            gravity = Gravity.CENTER
            includeFontPadding = false
        }
    }, update = {
        if (it.text != value) it.text = value
        it.setTextColor(ink.toArgb())
        it.setShadowLayer(6f, 0f, 2f, if (ink == Color.White) 0x440B2038 else 0x00000000)
        it.textSize = size
        it.typeface = when (face) {
            ClockFace.MODERN -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
            ClockFace.SERIF -> Typeface.SERIF
            ClockFace.MONO -> Typeface.MONOSPACE
        }
        it.maxLines = 1
        it.setAutoSizeTextTypeUniformWithConfiguration(22, size.toInt(), 1, android.util.TypedValue.COMPLEX_UNIT_SP)
    })
}

@Composable
internal fun HomeBackdrop(style: HomeStyle, picture: android.graphics.Bitmap?, night: Boolean) {
    if (picture == null) {
        Lake(night)
    } else {
        androidx.compose.foundation.Image(picture.asImageBitmap(), null, Modifier.fillMaxSize(),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            alignment = androidx.compose.ui.BiasAlignment(style.horizontal / 50f - 1f, style.vertical / 50f - 1f))
        Canvas(Modifier.fillMaxSize()) { drawRect(Color.Black.copy(alpha = style.shade / 100f)) }
    }
}

@Composable
private fun Lake(night: Boolean) {
    // Keep the mountain paths, highlights and stars in one display list. A moving
    // menu, clock tick or foreground scrim must not rebuild this static artwork.
    Canvas(Modifier.fillMaxSize().graphicsLayer {}) { drawLake(night) }
}

internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLake(night: Boolean) {
    val w = size.width
    val h = size.height
    val horizon = h * .685f
    val sky = if (night) listOf(Color(0xFF0C142F), Color(0xFF28385C), Color(0xFF926C89))
        else listOf(Color(0xFF154C70), Color(0xFF487E9F), Color(0xFFF4BC91))
    drawRect(Brush.verticalGradient(sky, endY = horizon))
    val random = Random(23)
    if (night) repeat(75) {
        drawCircle(Color.White.copy(alpha = random.nextFloat() * .6f + .2f),
            (.25f + random.nextFloat() * .65f).dp.toPx(), Offset(w * random.nextFloat(), h * random.nextFloat() * .5f))
    }
    val sun = Offset(w * .72f, h * .59f)
    val radius = size.minDimension * .059f
    drawCircle(Brush.radialGradient(listOf(Color(0x77FFF0B7), Color.Transparent), sun, radius * 4),
        radius * 4, sun)
    drawCircle(if (night) Color(0xFFE9EFFB) else Color(0xFFFFEDC7), radius, sun)
    fun ridge(color: Color, vararg points: Pair<Float, Float>) {
        val path = Path()
        path.moveTo(0f, h)
        for ((x, y) in points) path.lineTo(x * w, y * h)
        path.lineTo(w, h)
        path.close()
        drawPath(path, color)
    }
    ridge(if (night) Color(0xFF42456A) else Color(0xFF768AA1), 0f to .54f, .08f to .56f,
        .17f to .527f, .23f to .565f, .32f to .585f, .42f to .55f, .54f to .598f,
        .63f to .612f, .72f to .642f, .89f to .56f, 1f to .584f)
    ridge(if (night) Color(0xFF243451) else Color(0xFF456C87), 0f to .568f, .13f to .595f,
        .2f to .589f, .39f to .641f, .55f to .633f, .67f to .66f, .84f to .632f,
        .95f to .58f, 1f to .566f)
    val water = if (night) listOf(Color(0xFF50537A), Color(0xFF101D32))
        else listOf(Color(0xFF96ADC0), Color(0xFF225776))
    drawRect(Brush.verticalGradient(water, horizon, h), Offset(0f, horizon), Size(w, h - horizon))
    repeat(130) {
        val t = random.nextFloat()
        val x = sun.x + (random.nextFloat() - .5f) * radius * (2f + 2f * t)
        val y = horizon + t * (h - horizon)
        drawLine(Color(0xFFFDE6C6).copy(alpha = .36f * (1f - t)), Offset(x, y),
            Offset(x + radius * random.nextFloat(), y), 1.dp.toPx())
    }
    val forest = if (night) Color(0xFF101B2D) else Color(0xFF193E51)
    fun shore(x: Float) = .588f + x * .26f + .009f * sin(x * 13f)
    val edge = Path().apply {
        moveTo(0f, .79f * h)
        for (i in 0..120) {
            val x = i / 196f
            lineTo(x * w, shore(x) * h)
        }
        quadraticTo(.38f * w, .76f * h, 0f, .79f * h)
        close()
    }
    drawPath(edge, forest)
    val trees = Path()
    val count = (w / 4.dp.toPx()).toInt().coerceAtLeast(36)
    repeat(count) {
        val x = it * .59f / count
        val base = (shore(x) + .008f) * h
        val height = (.04f + .16f * random.nextFloat()) * size.minDimension * (1f - 1.53f * x)
        val center = x * w
        for (branch in 0..3) {
            val width = height * (.08f + branch * .035f)
            val top = base - height * (1f - branch * .19f)
            trees.moveTo(center, top)
            trees.lineTo(center + width, top + .43f * height)
            trees.lineTo(center - width, top + .43f * height)
            trees.close()
        }
    }
    drawPath(trees, forest)
    ridge(forest, 0f to .85f, .28f to .91f, .54f to .94f, .74f to .88f,
        .8f to .869f, .93f to .80f, 1f to .77f)
}
