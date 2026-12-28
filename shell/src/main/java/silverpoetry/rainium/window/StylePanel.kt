package silverpoetry.rainium.window

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.design.ActionStyle
import silverpoetry.rainium.design.BrowserButton
import silverpoetry.rainium.design.BrowserProgress
import silverpoetry.rainium.platform.HomeImages
import silverpoetry.rainium.platform.WallpaperImage
import silverpoetry.rainium.platform.decodeWallpaper
import java.io.IOException
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

internal fun HomeEditSession.frameImport(image: WallpaperImage) {
    val old = draft.style.wallpaper(editingPrivate)
    startFraming(WallpaperStyle(picture = UUID.randomUUID().toString().replace("-", ""),
        credit = image.credit, shade = old.shade), image.bitmap)
}

@Composable
internal fun WallpaperPanel(session: HomeEditSession, store: HomeImages) {
    val current = session.draft.style.wallpaper(session.editingPrivate)
    val busy = session.busy
    val failed = session.failed
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf("") }
    fun loadPicture(message: String, load: () -> WallpaperImage) {
        if (session.busy) return
        session.busy = true
        error = ""
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { load() }
                session.frameImport(result)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IOException) {
                error = message
            } catch (_: SecurityException) {
                error = "没有权限读取图片"
            } catch (_: IllegalArgumentException) {
                error = "无法使用这张图片"
            } finally {
                session.busy = false
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            if (uri.scheme != "content" || uri.authority.isNullOrBlank()) {
                error = "请选择图片文件"
            } else loadPicture("图片无法读取，请换一张") {
                WallpaperImage(decodeWallpaper(context.contentResolver, uri))
            }
        }
    }
    val colors = MaterialTheme.colorScheme
    if (busy) BrowserProgress(Modifier.fillMaxWidth())
    if (failed || error.isNotEmpty()) Text(if (failed) "保存失败，请重试" else error,
        modifier = Modifier.padding(horizontal = 12.dp), color = colors.error)
    WallpaperGallery(session, store, clearError = { error = "" },
        openBing = { session.show(HomeSheet.BING) },
        openPicker = {
            try { picker.launch(arrayOf("image/*")) }
            catch (_: android.content.ActivityNotFoundException) { error = "没有可用的图片选择器" }
        })
    if (current.picture != null) {
        @Composable fun Adjust(modifier: Modifier) {
            BrowserButton({ session.startFraming(current) }, modifier, enabled = !busy, style = ActionStyle.Tonal) {
                Icon(Icons.Outlined.Tune, null, Modifier.size(19.dp))
                Spacer(Modifier.width(8.dp))
                Text("调整位置与明暗")
            }
        }
        @Composable fun Credit(modifier: Modifier) {
            Text(current.credit, modifier.padding(horizontal = 8.dp), color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth >= 440.dp && current.credit.isNotBlank()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Credit(Modifier.weight(1f))
                    Adjust(Modifier)
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Adjust(Modifier.fillMaxWidth())
                    if (current.credit.isNotBlank()) Credit(Modifier)
                }
            }
        }
    }
}

internal val ClockFace.family: FontFamily get() = when (this) {
    ClockFace.MODERN -> FontFamily.SansSerif
    ClockFace.SERIF -> FontFamily.Serif
    ClockFace.MONO -> FontFamily.Monospace
}

private val ClockFace.label: String get() = when (this) {
    ClockFace.MODERN -> "现代"
    ClockFace.SERIF -> "衬线"
    ClockFace.MONO -> "等宽"
}

@Composable
internal fun ClockPanel(session: HomeEditSession) {
    val style = session.draft.style
    val colors = MaterialTheme.colorScheme
    val time = remember { LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)) }
    val shape = RoundedCornerShape(18.dp)
    val scale = LocalDensity.current.fontScale
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for (face in ClockFace.entries) {
            val selected = face == style.face
            val fill = if (selected) colors.primaryContainer else colors.surfaceContainerLowest.copy(alpha = .73f)
            val ink = if (selected) colors.primary else colors.onSurface
            BoxWithConstraints(Modifier.weight(1f).height((78 + 22 * scale).dp).clip(shape).background(fill)
                .then(if (selected) Modifier.border(2.dp, colors.primary, shape) else Modifier)
                .selectable(selected, enabled = !session.busy, role = Role.RadioButton) {
                    session.update(session.draft.copy(style = style.copy(face = face)))
                }.padding(horizontal = 5.dp), contentAlignment = Alignment.Center) {
                val size = (maxWidth.value / 3.25f).coerceIn(12f, 30f) / scale
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(time, Modifier.clearAndSetSemantics {}, color = ink, fontFamily = face.family, fontSize = size.sp,
                        fontWeight = if (face == ClockFace.MODERN) FontWeight.Medium else FontWeight.Normal,
                        lineHeight = (size * 1.16f).sp, letterSpacing = 0.sp, maxLines = 1)
                    Text(face.label, color = if (selected) colors.primary else colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
    HomeAdjustment("时钟大小", style.clockSize, 40..84, !session.busy) {
        session.update(session.draft.copy(style = style.copy(clockSize = it)))
    }
}
