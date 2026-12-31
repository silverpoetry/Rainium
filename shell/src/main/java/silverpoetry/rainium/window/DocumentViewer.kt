package silverpoetry.rainium.window

import silverpoetry.rainium.design.scrollSemantics
import androidx.compose.foundation.lazy.rememberLazyListState
import silverpoetry.rainium.design.ActionStyle
import silverpoetry.rainium.design.BrowserButton
import silverpoetry.rainium.design.BrowserDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import silverpoetry.rainium.design.R as Glyphs
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import silverpoetry.rainium.documents.*

@Composable
fun ReceivedDocument(uri: android.net.Uri, close: () -> Unit) {
    val context = LocalContext.current
    var source by remember(uri) { mutableStateOf<DocumentSource?>(null) }
    var failed by remember(uri) { mutableStateOf(false) }
    var choose by remember(uri) { mutableStateOf(false) }
    BackHandler(onBack = close)
    LaunchedEffect(uri) {
        try {
            source = DocumentSource.selected(context, uri)
            failed = source == null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // A provider exception may contain a private path or a temporary access token.
            failed = true
        }
    }
    Surface(Modifier.fillMaxSize()) {
        val file = source
        when {
            choose -> OpenLocalDocument(false, close)
            failed -> DocumentProblem("文件不可用，可能已移动或读取权限已过期。", "重新选择") { choose = true }
            file != null -> DocumentViewer(file, false, close)
            else -> DocumentWaiting()
        }
    }
}

// A picker, failure dialog or unreadable URI leaves the current page visible.
// Only a selected document can become an opaque destination.
internal class DocumentRoute(
    val selection: MutableState<DocumentSource?>,
    val motion: PageMotion?,
)

@Composable
internal fun rememberDocumentRoute(initial: DocumentSource? = null): DocumentRoute {
    val selection = remember(initial) { mutableStateOf(initial) }
    val motion = rememberPageMotion(selection.value != null)
    return remember(selection, motion) { DocumentRoute(selection, motion) }
}

@Composable
internal fun OpenLocalDocument(privateMode: Boolean, dismiss: () -> Unit,
    route: DocumentRoute = rememberDocumentRoute()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selected by route.selection
    var error by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) dismiss() else scope.launch {
            try {
                selected = DocumentSource.selected(context, uri)
                if (selected == null) error = "请选择 PDF、图片或文本文件。"
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "无法读取文件，请重新选择或检查文件权限。"
            }
        }
    }
    fun choose() {
        error = null
        try {
            picker.launch(DocumentPolicy.pickerTypes)
        } catch (_: ActivityNotFoundException) {
            error = "系统文件选择器不可用。"
        } catch (_: SecurityException) {
            error = "无法使用系统文件选择器。"
        }
    }
    LaunchedEffect(route.selection) { if (selected == null) choose() }
    error?.let { failure ->
        BrowserDialog(onDismissRequest = dismiss, title = { Text("无法打开") }, text = { Text(failure) },
            confirmButton = { Action(onClick = ::choose) { Text("重新选择") } },
            dismissButton = { Action(onClick = dismiss) { Text("返回") } })
    }
    if (route.motion != null) PageSlide(route.motion, selected != null) {
        val source = remember { selected } ?: return@PageSlide
        DocumentViewer(source, privateMode, dismiss)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DocumentViewer(file: DocumentSource, privateMode: Boolean, close: () -> Unit) {
    val context = LocalContext.current
    var retry by remember(file) { mutableIntStateOf(0) }
    BackHandler(onBack = close)
    var message by remember(file) { mutableStateOf<String?>(null) }
    fun openElsewhere() {
        try {
            val intent = Intent(Intent.ACTION_VIEW).setDataAndType(file.uri, file.mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.chooseFileReader(intent, privateMode)
        } catch (_: ActivityNotFoundException) {
            message = "没有可打开此文件的应用"
        } catch (_: SecurityException) {
            message = "文件权限已失效，请重新选择"
        }
    }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(
            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
            TopAppBar(
                title = { Text(file.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
                    style = MaterialTheme.typography.titleMedium) },
                windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top),
                navigationIcon = { IconButton(onClick = close) { Icon(painterResource(Glyphs.drawable.ic_back), "返回") } },
                actions = {
                    IconButton(onClick = { openElsewhere() }) { Icon(painterResource(R.drawable.ic_open_in_new), "用其他应用打开") }
                },
            )
            message?.let { issue ->
                LaunchedEffect(issue) { kotlinx.coroutines.delay(3600); message = null }
                Text(issue, Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                    color = MaterialTheme.colorScheme.error)
            }
            if (Build.VERSION.SDK_INT >= 29) key(file, retry) {
                DocumentContent(file, retry = { retry++ })
            } else DocumentProblem("当前系统需要使用其他应用打开文件。", "打开方式") { openElsewhere() }
        }
    }
}

@RequiresApi(29)
@Composable
private fun ColumnScope.DocumentContent(file: DocumentSource, retry: () -> Unit) {
    val context = LocalContext.current
    val reader = remember(file) { DocumentReader(context, file) }
    var body by remember(reader) { mutableStateOf<DocumentBody?>(null) }
    var error by remember(reader) { mutableStateOf<String?>(null) }
    DisposableEffect(reader) { onDispose { reader.close() } }
    LaunchedEffect(reader) {
        try {
            body = reader.open()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: SecurityException) {
            error = "读取权限已失效，请返回并重新选择文件。"
        } catch (problem: java.io.IOException) {
            // Provider exceptions may contain a private path. Display only fixed messages.
            error = when (problem.message) {
                "文件过大" -> if (file.kind == DocumentKind.TEXT) "文本超过 2 MB，请用其他应用打开。" else "文件超过 128 MB，请用其他应用打开。"
                "文件格式不受支持或已加密" -> "文件已损坏、需要密码或格式不受支持。"
                else -> "文件无法读取，可能已经移动或删除。"
            }
        } catch (_: Exception) {
            error = "文档无法显示。可以重新打开，或使用其他应用。"
        }
    }
    when (val document = body) {
        is DocumentBody.Pages -> DocumentPages(reader, document.count, file.kind, retry)
        is DocumentBody.Text -> TextDocument(document)
        null -> if (error == null) DocumentWaiting() else DocumentProblem(checkNotNull(error), "重新打开", retry)
    }
}

@Composable
private fun ColumnScope.TextDocument(document: DocumentBody.Text) {
    var size by remember { mutableIntStateOf(17) }
    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.TopCenter) {
        if (document.parts.isEmpty()) Text("空文件", Modifier.padding(32.dp))
        else SelectionContainer {
            val paragraphScroll = rememberLazyListState()
            LazyColumn(state = paragraphScroll,
                modifier = Modifier.scrollSemantics(paragraphScroll).widthIn(max = 780.dp).fillMaxHeight(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)) {
                items(document.parts.size) { index ->
                    Text(document.parts[index], fontSize = size.sp, lineHeight = (size * 1.55f).sp,
                        modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
    HorizontalDivider()
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { size-- }, enabled = size > 12) { Icon(Icons.Outlined.TextDecrease, "减小字号") }
        TextButton(onClick = { size = 17 }) { Text("$size") }
        IconButton(onClick = { size++ }, enabled = size < 36) { Icon(Icons.Outlined.TextIncrease, "增大字号") }
    }
}

@Composable
internal fun DocumentWaiting() {
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(240); show = true }
    if (show) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
    }
}

@Composable
internal fun DocumentProblem(detail: String, action: String, retry: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 400.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(Icons.Outlined.Description, null, Modifier.size(48.dp), MaterialTheme.colorScheme.onSurfaceVariant)
            Text(detail, style = MaterialTheme.typography.bodyMedium)
            BrowserButton(style = ActionStyle.Tonal, onClick = retry) { Text(action) }
        }
    }
}
