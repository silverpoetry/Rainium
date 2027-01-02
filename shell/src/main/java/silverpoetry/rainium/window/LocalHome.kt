package silverpoetry.rainium.window

import silverpoetry.rainium.design.LocalWallpaperInk
import android.graphics.Typeface
import android.view.Gravity
import android.widget.TextView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.shape.RoundedCornerShape
import silverpoetry.rainium.browser.*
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import silverpoetry.rainium.design.R as Icons
import silverpoetry.rainium.design.LocalMiuix
import silverpoetry.rainium.design.BrowserPalette
import silverpoetry.rainium.design.FloatingSurface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.clip

@Composable
internal fun LocalHome(privateMode: Boolean, showPrivateSites: Boolean, search: () -> Unit,
    layout: HomeLayout, active: Boolean, showEdit: Boolean, editLeft: Boolean, customize: (() -> HomeEditSession?)?, navigate: (String) -> Unit,
    picture: android.graphics.Bitmap?, restorableTabs: Int, editingAddress: Boolean,
    onSearchPosition: (Rect) -> Unit, kind: ToolbarKind, editing: HomeEditCommands?, pins: HomePins?,
    scan: (() -> Unit)?, moveSite: (Int, Int) -> Unit, dismissResume: (() -> Unit)? = null, resume: () -> Unit) {
    val editor = editing?.session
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
        val style = layout.style
        val wallpaper = (editor?.framing ?: style.wallpaper(privateMode))
            .forAppearance(androidx.compose.foundation.isSystemInDarkTheme())
        val background = editor?.framingImage ?: picture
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
        val blocks = if (emptySites) layout.order.filterNot { it in layout.hidden } else layout.visible(privateMode, showPrivateSites)
        HomeCanvas(Modifier.align(Alignment.TopCenter)
            .padding(bottom = controlsHeight)
            .fillMaxSize(), blocks, layout, kind, top, style.spacing.dp,
            if (canResume) (100.dp - controlsHeight).coerceAtLeast(0.dp) else 0.dp,
            editor?.takeIf { it.framing == null }, customize.takeIf { allowEdit }) { block, gridViewport ->
                when (block) {
                    HomeBlock.CLOCK -> {
                        val tone = remember(background, wallpaper, viewport, clock) {
                            clockContrast(background, wallpaper, viewport, clock)
                        }
                        // A short tap enters the clock editor. HomeCanvas still owns a
                        // long press and keeps the original pointer for dragging.
                        val settings = if (!allowEdit) Modifier else Modifier.clickable(
                            interactionSource = null, indication = null,
                            role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "设置时钟",
                        ) { customize.invoke()?.inspect(HomeBlock.CLOCK) }
                        Column(Modifier.fillMaxWidth().then(settings).onGloballyPositioned {
                            if (background != null && editor?.dragging == null) clock = it.boundsInRoot()
                        }, horizontalAlignment = Alignment.CenterHorizontally) {
                            // The canvas scrolls on short windows. Only actual text width can
                            // constrain the requested size, never landscape orientation.
                            HomeClock(style.face, style.clockSize.toFloat(), tone.ink, !compact, active)
                        }
                    }
                    HomeBlock.SEARCH -> Box(Modifier.onGloballyPositioned { if (!editingAddress) onSearchPosition(Rect(it.positionInRoot(), it.size.toSize())) }
                        .alpha(if (editingAddress) 0f else 1f)) {
                        if (editor?.framingPrivate == true) {
                            BrowserPalette(LocalMiuix.current, PrivateBrowserColors) {
                                HomeSearch(true, null, null, null, width)
                            }
                        } else HomeSearch(privateMode, search.takeIf { editor == null }, edit, scan, width)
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
                        }, editor?.pictures.orEmpty(), editor, gridViewport, wallpaper.solidInk ?: Color.White)
                }
        }
        if (editor?.framing != null) WallpaperPan(editor, background)
        if (editing != null) {
            if (topBar) TabletHomeEditor(editing, stacked, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp))
            else HomeEditHeader(editing, Modifier.align(Alignment.TopCenter).padding(top = 6.dp))
        }
        if (showEdit && edit != null) {
            val position = if (topBar) Modifier.align(if (editLeft) Alignment.BottomStart else Alignment.BottomEnd)
                .padding(horizontal = 16.dp).padding(bottom = 16.dp)
            else Modifier.align(if (editLeft) Alignment.TopStart else Alignment.TopEnd)
                .padding(horizontal = 12.dp).padding(top = 6.dp)
            HomeCapsule(position, privateMode = false) {
                IconButton(onClick = edit, modifier = Modifier.size(48.dp)) {
                    Icon(painterResource(R.drawable.ic_edit), "自定义主页", Modifier.size(20.dp))
                }
            }
        }
        if (editor == null && canResume && !editingAddress) {
            HomeCapsule(Modifier.align(Alignment.BottomCenter).padding(horizontal =
                if (topBar && showEdit && edit != null && maxWidth < 600.dp) 80.dp else 20.dp, vertical = 16.dp)
                .widthIn(max = 440.dp), privateMode = false) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f, fill = false)
                        .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = resume)
                        .heightIn(min = 48.dp)
                        .padding(start = 18.dp, end = if (dismissResume != null) 10.dp else 18.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("恢复上次的 ${restorableTabs} 个标签页", Modifier.weight(1f, fill = false),
                            style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (dismissResume == null) {
                            Icon(painterResource(Icons.drawable.ic_arrow), null, Modifier.size(18.dp))
                        }
                    }
                    if (dismissResume != null) {
                        Box(Modifier.width(1.dp).height(18.dp).background(LocalContentColor.current.copy(alpha = .16f)))
                        silverpoetry.rainium.design.NamedIconButton("关闭恢复提示", dismissResume, modifier = Modifier.size(48.dp)) {
                            Icon(painterResource(R.drawable.ic_close), null, Modifier.size(16.dp),
                                tint = LocalContentColor.current.copy(alpha = .72f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeCapsule(modifier: Modifier, privateMode: Boolean, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    if (LocalMiuix.current) {
        val fallback = LocalWallpaperInk.current ?: if (privateMode) PrivateBarInk else colors.onSurface
        val photo = LocalHomePhoto.current
        var ink by remember(photo, fallback) { mutableStateOf(fallback) }
        // Only a photo needs sampling. Track the capsule in coarse steps, not
        // every scroll pixel. Recompose only this control if the ink changes.
        val sample = if (photo == null) Modifier else {
            val step = with(androidx.compose.ui.platform.LocalDensity.current) { 24.dp.roundToPx().coerceAtLeast(1) }
            remember(photo, fallback, step) {
                var column = Int.MIN_VALUE
                var row = Int.MIN_VALUE
                var width = 0
                Modifier.onGloballyPositioned { coordinates ->
                    val origin = coordinates.positionInRoot()
                    val x = origin.x.toInt() / step
                    val y = origin.y.toInt() + coordinates.size.height / 2
                    if (column != x || row != y / step || width != coordinates.size.width) {
                        column = x
                        row = y / step
                        width = coordinates.size.width
                        ink = photo.inkAt(y, origin.x, width.toFloat())
                    }
                }
            }
        }
        CompositionLocalProvider(LocalWallpaperInk provides ink, LocalContentColor provides ink) {
            FloatingSurface(modifier.then(sample), if (privateMode) colors.surfaceContainerHigh else colors.surface) {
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
internal fun HomeBackdrop(
    style: WallpaperStyle, picture: android.graphics.Bitmap?, privateMode: Boolean, cacheArtwork: Boolean = false,
) {
    val solid = style.solidColor
    if (solid != null) {
        Canvas(Modifier.fillMaxSize()) { drawRect(solid) }
    } else if (picture == null) {
        // A display list alone replays every path and gradient for each glass sample.
        // Rasterize the live wallpaper once at window resolution. Keep previews cheap.
        Canvas(Modifier.fillMaxSize().graphicsLayer {
            compositingStrategy = if (cacheArtwork) CompositingStrategy.Offscreen else CompositingStrategy.Auto
        }) { drawWallpaper(style.artwork, privateMode) }
    } else {
        androidx.compose.foundation.Image(picture.asImageBitmap(), null, Modifier.fillMaxSize(),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            alignment = androidx.compose.ui.BiasAlignment(style.horizontal / 50f - 1f, style.vertical / 50f - 1f))
        Canvas(Modifier.fillMaxSize()) { drawRect(Color.Black.copy(alpha = style.shade / 100f)) }
    }
}
