package silverpoetry.rainium.scanner

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

private val mint = Color(0xFF88F3D0)
private val night = Color(0xFF0C171C)

@Composable
fun QrScanner(open: (String) -> Unit, close: () -> Unit) {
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
    var flash by remember { mutableStateOf<(() -> Unit)?>(null) }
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
                Lifecycle.Event.ON_PAUSE -> { resumed = false; lit = false; flash = null }
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    fun reset() { result = null; lit = false; flash = null; error = "" }
    BackHandler { if (result == null) close() else reset() }
    val live = access && resumed && !failed && result == null && !picking
    LaunchedEffect(live) { if (!live) streaming = false }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF183C40), night, Color(0xFF102329))))) {
        if (live) CameraFeed(Modifier.fillMaxSize(), { flash = it }, { lit = it }, { streaming = it }, { failed = true; lit = false },
            { if (!picking && resumed && result == null) { result = it; lit = false } })
        val code = result
        if (code != null) {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) { ResultCard(code, open, ::reset) }
        } else {
            val safe = WindowInsets.safeDrawing
            BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(safe)) {
                val horizontal = maxWidth > maxHeight && maxHeight < 540.dp
                val frame = minOf(maxWidth * (if (horizontal) .46f else .73f), maxHeight * .48f, 340.dp)
                val center = if (horizontal) Alignment.CenterStart else Alignment.Center
                if (live) Canvas(Modifier.matchParentSize()) {
                    val half = frame.toPx() / 2f
                    val cx = if (horizontal) size.width * .27f else size.width / 2f
                    val cy = size.height / 2f - if (horizontal) 0f else 30.dp.toPx()
                    val mask = Path().apply {
                        fillType = PathFillType.EvenOdd
                        addRect(androidx.compose.ui.geometry.Rect(
                            -safe.getLeft(this@Canvas, layoutDirection).toFloat(),
                            -safe.getTop(this@Canvas).toFloat(),
                            size.width + safe.getRight(this@Canvas, layoutDirection),
                            size.height + safe.getBottom(this@Canvas)))
                        addRoundRect(androidx.compose.ui.geometry.RoundRect(cx - half, cy - half,
                            cx + half, cy + half, androidx.compose.ui.geometry.CornerRadius(18.dp.toPx())))
                    }
                    drawPath(mask, night.copy(alpha = .56f))
                }
                Box(Modifier.align(center).then(if (horizontal) Modifier.fillMaxWidth(.54f) else Modifier.fillMaxWidth())
                    .padding(bottom = if (horizontal) 0.dp else 60.dp), contentAlignment = Alignment.Center) {
                    ScanFrame(frame, live)
                    if (!live) Column(Modifier.widthIn(max = frame).padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (picking) CircularProgressIndicator(color = mint)
                        else {
                            Icon(painterResource(R.drawable.scanner_scan), null, Modifier.size(44.dp), tint = mint)
                            Text(when {
                                failed -> "相机暂时不可用"
                                denied -> "未获得相机权限"
                                else -> "使用相机扫描二维码"
                            }, color = Color.White, textAlign = TextAlign.Center)
                            Button(onClick = {
                                failed = false
                                if (!access) permission.launch(Manifest.permission.CAMERA)
                            }, colors = ButtonDefaults.buttonColors(containerColor = mint, contentColor = night)) {
                                Text(if (failed || denied) "重试" else "开启相机")
                            }
                        }
                    }
                }
                Column(Modifier.align(if (horizontal) Alignment.CenterEnd else Alignment.BottomCenter)
                    .fillMaxWidth(if (horizontal) .46f else 1f).padding(horizontal = 12.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Surface(color = night.copy(alpha = .8f), shape = RoundedCornerShape(18.dp)) {
                        Text(error.ifBlank { when { live && streaming -> "将二维码放入框内"; live -> "正在启动相机"; else -> "也可以从相册选择图片" } },
                            Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = Color.White,
                            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (live) flash?.let { toggle -> Tool(if (lit) "关灯" else "补光", R.drawable.scanner_flash, lit, toggle) }
                        if (!picking) Tool("相册", R.drawable.scanner_gallery, false) {
                            error = ""
                            picking = true
                            lit = false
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
        Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(night.copy(alpha = .85f), Color.Transparent)))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = close, modifier = Modifier.background(night.copy(alpha = .7f), CircleShape)) {
                Icon(painterResource(R.drawable.scanner_close), "关闭扫码", tint = Color.White)
            }
            Text(if (code == null) "扫一扫" else "识别结果", Modifier.weight(1f), color = Color.White,
                textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.width(48.dp))
        }
    }
}

@Composable
private fun Tool(label: String, icon: Int, active: Boolean, click: () -> Unit) {
    FilledTonalButton(onClick = click, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = if (active) mint else Color(0xFF284247),
            contentColor = if (active) night else Color.White)) {
        Icon(painterResource(icon), null, Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}

@Composable
private fun ScanFrame(side: androidx.compose.ui.unit.Dp, live: Boolean) {
    Canvas(Modifier.size(side)) {
        val width = size.width
        val path = Path().apply {
            moveTo(0f, width * .12f)
            lineTo(0f, 18.dp.toPx())
            quadraticTo(0f, 0f, 18.dp.toPx(), 0f)
            lineTo(width * .12f, 0f)
        }
        repeat(4) {
            rotate(90f * it) {
                drawPath(path, mint, style = androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx(), cap = StrokeCap.Round))
            }
        }
        if (live) drawLine(Brush.horizontalGradient(listOf(Color.Transparent, mint, Color.Transparent)),
            Offset(0f, center.y), Offset(width, center.y), 2.dp.toPx())
    }
}

@Composable
private fun ResultCard(code: ScanResult, open: (String) -> Unit, reset: () -> Unit) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().padding(top = 72.dp, bottom = 16.dp, start = 20.dp, end = 20.dp),
        contentAlignment = Alignment.Center) {
        Surface(Modifier.widthIn(max = 480.dp), shape = RoundedCornerShape(28.dp)) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(code.authority ?: "文本", style = MaterialTheme.typography.titleLarge)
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
