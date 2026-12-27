package silverpoetry.rainium.window

import silverpoetry.rainium.design.browserVerticalScroll
import silverpoetry.rainium.design.BrowserProgress
import silverpoetry.rainium.design.CategoryChip
import android.graphics.Bitmap
import silverpoetry.rainium.design.LocalMiuix
import silverpoetry.rainium.design.MiuixChoice
import silverpoetry.rainium.design.PreferenceSlider
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.platform.WallpaperImage
import silverpoetry.rainium.platform.BingPictureSource
import silverpoetry.rainium.platform.decodeWallpaper
import java.io.IOException
import java.util.UUID
import kotlin.math.roundToInt

@Composable
internal fun StylePanel(style: HomeStyle, bing: BingPictureSource?, busy: Boolean,
    setBusy: (Boolean) -> Unit, change: (HomeStyle) -> Unit, replace: (HomeStyle, Bitmap?) -> Unit, failed: Boolean,
    frame: (HomeStyle, Bitmap?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf("") }
    fun loadPicture(message: String, load: () -> WallpaperImage) {
        if (busy) return
        setBusy(true)
        error = ""
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { load() }
                frame(style.copy(picture = UUID.randomUUID().toString().replace("-", ""),
                    credit = result.credit, horizontal = 50, vertical = 50), result.bitmap)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IOException) {
                error = message
            } catch (_: SecurityException) {
                error = "没有权限读取图片"
            } catch (_: IllegalArgumentException) {
                error = "无法使用这张图片"
            } finally {
                setBusy(false)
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
    Column(Modifier.fillMaxWidth().browserVerticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (busy) BrowserProgress(Modifier.fillMaxWidth())
        if (failed || error.isNotEmpty()) Text(if (failed) "保存失败，请重试" else error,
            modifier = Modifier.padding(horizontal = 12.dp), color = colors.error)
        HomeToolGroup {
            SettingLink("本地图片", "", R.drawable.ic_page, enabled = !busy) {
                try { picker.launch(arrayOf("image/*")) }
                catch (_: android.content.ActivityNotFoundException) { error = "没有可用的图片选择器" }
            }
            if (bing != null) SettingLink("必应今日", style.credit, R.drawable.ic_site, enabled = !busy) {
                loadPicture("暂时无法获取必应壁纸，原壁纸已保留") { bing.fetchToday() }
            }
            if (style.picture != null) {
                SettingLink("调整壁纸位置和明暗", "", R.drawable.ic_toolbar, enabled = !busy) { frame(style, null) }
                TextButton(onClick = {
                    replace(style.copy(picture = null, credit = ""), null)
                    error = ""
                }, enabled = !busy, modifier = Modifier.padding(start = 4.dp)) { Text("恢复默认壁纸") }
            }
        }
        HomeToolGroup {
            val faces = ClockFace.entries
            val names = faces.map { face ->
                when (face) {
                    ClockFace.MODERN -> "现代"
                    ClockFace.SERIF -> "衬线"
                    ClockFace.MONO -> "等宽"
                }
            }
            if (LocalMiuix.current) MiuixChoice("时钟字体", names, faces.indexOf(style.face), enabled = !busy) {
                change(style.copy(face = faces[it]))
            } else Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp)) {
                Text("时钟字体", color = colors.primary, style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    names.forEachIndexed { index, label ->
                        val face = faces[index]
                        CategoryChip(label, style.face == face, enabled = !busy) { change(style.copy(face = face)) }
                    }
                }
            }
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
                Adjust("时钟大小", style.clockSize, 40..84, !busy) { change(style.copy(clockSize = it)) }
                Adjust("组件间距", style.spacing, 8..52, !busy) { change(style.copy(spacing = it)) }
            }
        }
    }
}

@Composable
private fun Adjust(label: String, value: Int, limits: IntRange, enabled: Boolean, update: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(value.toString(), color = MaterialTheme.colorScheme.primary)
    }
    PreferenceSlider(value.toFloat(), { update(it.roundToInt()) },
        range = limits.first.toFloat()..limits.last.toFloat(), enabled = enabled)
}
