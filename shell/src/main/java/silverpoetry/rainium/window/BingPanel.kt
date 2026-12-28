package silverpoetry.rainium.window

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.*
import silverpoetry.rainium.design.BrowserButton
import silverpoetry.rainium.platform.BingPhoto
import silverpoetry.rainium.platform.BingWallpaper

/** Only the open gallery and its crop screen retain the week and one preview. */
internal class BingSelection {
    var week by mutableStateOf(emptyList<BingPhoto>())
    var index by mutableIntStateOf(0)
    val thumbnails = mutableStateMapOf<BingPhoto, Bitmap>()
    var preview by mutableStateOf<Pair<BingPhoto, Bitmap>?>(null)
}

private val galleryIO = Dispatchers.IO.limitedParallelism(3)

private suspend fun <T> readImage(load: () -> T): T? = try {
    withContext(galleryIO) {
        ensureActive()
        load().also { if (it is Bitmap) it.prepareToDraw() }
    }
} catch (_: IOException) {
    null
} catch (_: IllegalArgumentException) {
    null
} catch (_: SecurityException) {
    null
}

@Composable
internal fun BingPanel(session: HomeEditSession, gallery: BingSelection) {
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var retry by remember { mutableIntStateOf(0) }
    var unavailable by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    LaunchedEffect(gallery, retry) {
        if (gallery.week.isEmpty()) {
            val photos = readImage { BingWallpaper.week() }
            if (photos == null) unavailable = true else gallery.week = photos
        }
    }
    val photo = gallery.week.getOrNull(gallery.index)
    var previewFailed by remember(photo, retry) { mutableStateOf(false) }
    var importFailed by remember(photo) { mutableStateOf(false) }
    val hero = gallery.preview?.takeIf { it.first == photo }?.second
    LaunchedEffect(photo, retry) {
        if (photo != null && hero == null) {
            val bitmap = readImage { BingWallpaper.preview(photo) }
            if (bitmap == null) previewFailed = true else gallery.preview = photo to bitmap
        }
    }
    val today = remember { LocalDate.now() }
    EditorGroup {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val reload: () -> Unit = { unavailable = false; retry++ }
            val failed = unavailable || previewFailed
            if (maxWidth >= 440.dp) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    BingPreview(photo, hero, failed, reload, Modifier.fillMaxWidth(.59f))
                    if (photo != null) BingCaption(photo, Modifier.weight(1f))
                }
            } else {
                Column {
                    BingPreview(photo, hero, failed, reload, Modifier.fillMaxWidth())
                    if (photo != null) BingCaption(photo, Modifier.fillMaxWidth())
                }
            }
        }
    }
    if (photo != null) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = ((maxWidth - 1.dp) / 7).coerceIn(48.dp, 74.dp)
            val aspect = if (maxWidth >= 440.dp) 1.24f else .84f
            val dayText = (12.5f / LocalDensity.current.fontScale.coerceAtLeast(1f)).sp
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
                horizontalArrangement = Arrangement.Center) {
                for ((i, day) in gallery.week.withIndex()) key(day) {
                    val selected = day == photo
                    LaunchedEffect(day, retry) {
                        if (gallery.thumbnails[day] == null) {
                            readImage { BingWallpaper.thumbnail(day) }?.let { gallery.thumbnails[day] = it }
                        }
                    }
                    val tile = gallery.thumbnails[day]
                    val shape = RoundedCornerShape(14.dp)
                    Column(Modifier.width(width).clip(shape).selectable(selected, enabled = !importing,
                        role = Role.RadioButton) { gallery.index = i }.padding(horizontal = 1.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(Modifier.fillMaxWidth().aspectRatio(aspect)
                            .then(if (selected) Modifier.border(2.dp, colors.primary, shape) else Modifier)
                            .padding(3.5.dp).clip(RoundedCornerShape(11.dp)).background(colors.surfaceContainerHigh)) {
                            if (tile != null) Image(tile.asImageBitmap(), day.title, Modifier.matchParentSize(),
                                contentScale = ContentScale.Crop)
                        }
                        val label = if (day.date == today) "今天" else day.date.monthValue.toString() + "/" + day.date.dayOfMonth
                        Text(label, color = if (selected) colors.primary else colors.onSurface, fontSize = dayText,
                            maxLines = 1, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            }
        }
        if (importFailed) Text("高清图片加载失败，请重试", style = MaterialTheme.typography.bodyMedium, color = colors.error)
        BrowserButton(onClick = {
            if (importing) return@BrowserButton
            importing = true
            importFailed = false
            scope.launch {
                try {
                    val result = readImage { BingWallpaper.fullSize(photo) }
                    if (result != null && session.bing === gallery && session.sheet == HomeSheet.BING) {
                        session.frameImport(result)
                    } else importFailed = true
                } finally {
                    importing = false
                }
            }
        }, modifier = Modifier.fillMaxWidth(), enabled = !importing && hero != null) {
            if (importing) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = LocalContentColor.current)
                Spacer(Modifier.width(8.dp))
            }
            Text(when {
                importing -> "正在加载高清图片"
                session.editingPrivate -> "预览无痕主页"
                else -> "预览普通主页"
            })
        }
    }
}

@Composable
private fun BingPreview(photo: BingPhoto?, hero: Bitmap?, failed: Boolean, reload: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.aspectRatio(16f / 9f).clip(RoundedCornerShape(20.dp))
        .background(colors.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        if (photo != null && hero != null) {
            Image(hero.asImageBitmap(), photo.location, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            val date = photo.date
            Text(date.monthValue.toString() + "月" + date.dayOfMonth + "日",
                Modifier.align(Alignment.TopStart).padding(12.dp).background(Color.Black.copy(alpha = .46f), CircleShape)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                color = Color.White, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.labelMedium)
        } else if (failed) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("暂时无法加载图片", style = MaterialTheme.typography.bodyMedium)
                TextButton(reload) { Text("重新加载") }
            }
        } else {
            CircularProgressIndicator(Modifier.size(25.dp), strokeWidth = 2.5.dp)
        }
    }
}

@Composable
private fun BingCaption(photo: BingPhoto, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(photo.title.ifBlank { photo.location }, fontWeight = FontWeight.SemiBold, fontSize = 18.sp,
            lineHeight = 24.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (photo.title.isNotBlank()) Text(photo.location, style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant)
        if (photo.author.isNotBlank()) Text("© " + photo.author, style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant)
    }
}
