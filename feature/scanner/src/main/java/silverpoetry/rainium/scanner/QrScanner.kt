package silverpoetry.rainium.scanner

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*
import java.io.IOException

@Composable
fun QrScanner(active: Boolean, open: (String) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val owner = LocalLifecycleOwner.current
    DisposableEffect(hostView) {
        val sounds = hostView.isSoundEffectsEnabled
        hostView.isSoundEffectsEnabled = false
        onDispose { hostView.isSoundEffectsEnabled = sounds }
    }
    fun permitted() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var access by remember { mutableStateOf(permitted()) }
    var resumed by remember { mutableStateOf(false) }
    var streaming by remember { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var controls by remember { mutableStateOf<CameraControls?>(null) }
    var lit by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<ScanResult?>(null) }
    val scope = rememberCoroutineScope()
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        access = it
        denied = !it
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) picking = false
        else scope.launch {
            try {
                result = withContext(Dispatchers.IO) { readGallery(context.contentResolver, uri) }
                if (result == null) error = "图片中未识别到二维码"
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IOException) {
                error = "图片过大或无法读取"
            } catch (_: RuntimeException) {
                error = "无法读取这张图片"
            } finally { picking = false }
        }
    }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> { access = permitted(); resumed = true }
                Lifecycle.Event.ON_PAUSE -> { resumed = false; lit = false; controls = null }
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    fun reset() { result = null; lit = false; controls = null; error = "" }
    BackHandler(enabled = active) { if (result == null) close() else reset() }
    val live = active && access && resumed && !failed && result == null && !picking
    LaunchedEffect(live) { if (!live) streaming = false }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
        listOf(Color(0xFF17283C), Color(0xFF101D32), Color(0xFF070C16))))) {
        if (live) CameraFeed(Modifier.fillMaxSize(), controls, { controls = it }, { lit = it }, { streaming = it },
            { failed = true; lit = false }, { if (!picking && resumed && result == null) { result = it; lit = false } })
        if (!streaming) Canvas(Modifier.matchParentSize()) {
            drawRect(Brush.radialGradient(listOf(Color(0x6C1963C6), Color.Transparent),
                center = Offset(size.width * .42f, size.height * .4f), radius = size.minDimension * .83f))
        }
        val safe = WindowInsets.safeDrawing
        val code = result
        Column(Modifier.fillMaxSize().windowInsetsPadding(safe).padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            // The mask extends past the frame. Keep the title and close action above it.
            Row(Modifier.fillMaxWidth().zIndex(1f).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                IconButton(close, Modifier.background(glass, CircleShape)) {
                    Icon(painterResource(R.drawable.scanner_close), "关闭扫码", tint = Color.White)
                }
                androidx.compose.animation.Crossfade(code != null, label = "title") { read ->
                    Text(if (read) "识别结果" else "扫一扫", color = Color.White,
                        style = MaterialTheme.typography.titleLarge)
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                val wide = maxWidth > maxHeight * 1.2f
                val side = minOf(340.dp, maxWidth * (if (wide) .46f else .78f),
                    maxHeight * (if (wide) .84f else .56f))
                if (streaming && code == null) Canvas(Modifier.matchParentSize()) {
                    val half = side.toPx() / 2f
                    val cx = size.width * if (wide) .25f else .5f
                    val cy = size.height * if (wide) .5f else .40f
                    val bounds = androidx.compose.ui.geometry.Rect(cx - half, cy - half, cx + half, cy + half)
                    val mask = Path().apply {
                        fillType = PathFillType.EvenOdd
                        addRect(androidx.compose.ui.geometry.Rect(-size.width, -size.height * 2, size.width * 2, size.height * 3))
                        addRoundRect(androidx.compose.ui.geometry.RoundRect(bounds, androidx.compose.ui.geometry.CornerRadius(29.dp.toPx())))
                    }
                    drawPath(mask, Color(0x85031121))
                }
                if (code != null) {
                    ResultCard(code, open, ::reset)
                } else {
                    val ratio = if (wide) .25f else .5f
                    Box(Modifier.align(Alignment.TopStart).offset(maxWidth * ratio - side / 2,
                        maxHeight * (if (wide) .5f else .40f) - side / 2).size(side),
                        contentAlignment = Alignment.Center) {
                        ScanFrame(live && streaming)
                        if (picking || (live && !streaming)) CircularProgressIndicator(Modifier.size(34.dp), color = Color.White)
                        else if (!live) Column(Modifier.padding(12.dp).verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            if (side >= 190.dp) Icon(painterResource(R.drawable.scanner_scan), null,
                                Modifier.size(50.dp), tint = Color.White)
                            Text(when {
                                failed -> "相机暂时不可用"
                                denied -> "相机权限已关闭"
                                else -> "用相机扫描二维码"
                            }, color = Color.White, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
                            Button(onClick = {
                                failed = false
                                error = ""
                                if (!access) {
                                    val activity = context as? android.app.Activity
                                    if (denied && activity != null && !activity.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
                                        try {
                                            activity.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                Uri.fromParts("package", context.packageName, null)))
                                        } catch (_: android.content.ActivityNotFoundException) {
                                            error = "请在系统设置中允许相机权限"
                                        }
                                    } else permission.launch(Manifest.permission.CAMERA)
                                }
                            }, modifier = Modifier.heightIn(min = 48.dp), colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF4980F5), contentColor = Color.White)) {
                                Text(when {
                                    failed -> "重试"
                                    denied && (context as? android.app.Activity)?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == false -> "去设置"
                                    else -> "开启相机"
                                })
                            }
                        }
                    }
                    val dock = if (wide) Modifier.align(Alignment.CenterEnd).fillMaxWidth(.49f)
                        else Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = maxHeight * .3f)
                    Column(dock.verticalScroll(rememberScrollState()).padding(vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(when {
                            error.isNotBlank() -> error
                            picking -> "正在识别图片…"
                            live && !streaming -> "正在打开相机…"
                            live -> "将二维码放入框内"
                            else -> "也可以直接选择相册里的图片"
                        }, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = .88f),
                            textAlign = TextAlign.Center)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            if (streaming) controls?.takeIf { it.maxZoom > 1f }?.let { ZoomButton(it) }
                            val toggle = controls?.flash
                            if (toggle != null && live) ScanTool(R.drawable.scanner_flash,
                                if (lit) "关灯" else "开灯", lit, true, toggle)
                            ScanTool(R.drawable.scanner_gallery, "相册", false, !picking) {
                                error = ""
                                picking = true
                                try { gallery.launch(arrayOf("image/*")) }
                                catch (_: android.content.ActivityNotFoundException) {
                                    picking = false
                                    error = "没有可用的图片选择器"
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val glass = Color.White.copy(alpha = .14f)

@Composable
private fun ScanTool(icon: Int, label: String, on: Boolean, enabled: Boolean, action: () -> Unit) {
    val ink = if (on) Color(0xFF102238) else Color.White
    Row(Modifier.clip(CircleShape).background(if (on) Color.White else glass)
        .border(1.dp, Color.White.copy(alpha = .15f), CircleShape)
        .clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = action)
        .heightIn(min = 52.dp).padding(horizontal = 13.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), null, Modifier.size(21.dp), tint = ink)
        Text(label, color = ink, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun ZoomButton(controls: CameraControls) {
    val tenths = (controls.zoom * 10 + .5f).toInt()
    val label = if (tenths % 10 == 0) "${tenths / 10}×" else "${tenths / 10}.${tenths % 10}×"
    val limit = minOf(3f, controls.maxZoom)
    val next = when {
        controls.zoom >= limit - .01f -> 1f
        controls.zoom < 1.99f -> minOf(2f, limit)
        else -> limit
    }
    Box(Modifier.clip(CircleShape).background(glass)
        .border(1.dp, Color.White.copy(alpha = .15f), CircleShape)
        .clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "切换变焦倍数") {
            controls.zoomTo(next)
        }.sizeIn(minWidth = 52.dp, minHeight = 52.dp).padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center) {
        Text(label, color = Color.White, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
internal fun FocusRing(center: Offset) {
    Canvas(Modifier.fillMaxSize()) {
        val radius = 30.dp.toPx()
        val top = Offset(center.x - radius, center.y - radius)
        val box = androidx.compose.ui.geometry.Size(radius * 2f, radius * 2f)
        val corners = androidx.compose.ui.geometry.CornerRadius(12.dp.toPx())
        drawRoundRect(Color.Black.copy(alpha = .24f), top, box, corners,
            style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx()))
        drawRoundRect(Color.White, top, box, corners,
            style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
    }
}

@Composable
private fun ScanFrame(live: Boolean) {
    val line = if (live) {
        val transition = rememberInfiniteTransition(label = "scan")
        transition.animateFloat(.08f, .92f, infiniteRepeatable(tween(1900), RepeatMode.Reverse), label = "position")
    } else null
    Spacer(Modifier.fillMaxSize().drawWithCache {
        val w = size.width
        val r = minOf(29.dp.toPx(), w * .19f)
        val corner = Path().apply {
            moveTo(0f, r * 1.6f)
            lineTo(0f, r)
            arcTo(androidx.compose.ui.geometry.Rect(0f, 0f, 2 * r, 2 * r), 180f, 90f, false)
            lineTo(1.6f * r, 0f)
        }
        val border = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx())
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx(), cap = StrokeCap.Round)
        val light = Brush.horizontalGradient(listOf(Color.Transparent, Color(0xFF82DDFF), Color.Transparent))
        val thickness = 2.dp.toPx()
        onDrawBehind {
            drawRoundRect(Color.White.copy(alpha = .16f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(r),
                style = border)
            repeat(4) { i -> rotate(90f * i) { drawPath(corner, Color.White, style = stroke) } }
            if (line != null) {
                val y = line.value * w
                drawLine(light, Offset(0f, y), Offset(w, y), thickness, StrokeCap.Round)
            }
        }
    })
}

@Composable
private fun ResultCard(code: ScanResult, open: (String) -> Unit, reset: () -> Unit) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().padding(vertical = 12.dp),
        contentAlignment = Alignment.Center) {
        Surface(Modifier.widthIn(max = 480.dp), shape = RoundedCornerShape(28.dp)) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(code.authority ?: "二维码文本", style = MaterialTheme.typography.titleLarge, maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(code.text, Modifier.fillMaxWidth().heightIn(max = 180.dp).verticalScroll(rememberScrollState()),
                    style = MaterialTheme.typography.bodyMedium)
                code.destination?.let { url ->
                    Button(onClick = { open(url) }, modifier = Modifier.fillMaxWidth()) { Text("打开网页") }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = {
                        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(
                            ClipData.newPlainText("扫码结果", code.text))
                        copied = true
                    }) { Text(if (copied) "已复制" else "复制") }
                    TextButton(onClick = reset) { Text("重新扫描") }
                }
            }
        }
    }
}
