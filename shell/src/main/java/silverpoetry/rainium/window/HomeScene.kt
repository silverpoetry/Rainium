package silverpoetry.rainium.window

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import silverpoetry.rainium.browser.WallpaperStyle
import kotlin.math.roundToInt

/** A gesture must never filter a full-size display surface. Prepare the small,
 * local wallpaper once per editor. The only per-frame work is a texture blend. */
@Composable
internal fun HomeScene(editor: HomeEditSession?, style: WallpaperStyle, picture: Bitmap?, privateMode: Boolean) {
    if (style.solid != null) {
        HomeBackdrop(style, null, privateMode)
        return
    }
    val size = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current.density
    val direction = LocalLayoutDirection.current
    val source = remember(size, style, picture, privateMode, density, direction) {
        mutableStateOf<ImageBitmap?>(null)
    }
    val editing = editor != null && editor.framing == null
    if (editing) LaunchedEffect(source) {
        if (source.value == null && size.width > 0 && size.height > 0) {
            source.value = withContext(Dispatchers.Default) {
                softWallpaper(size, style, picture, privateMode, density, direction)
            }
        }
    }
    val image = source.value
    val amount = animateFloatAsState(when {
        !editing || image == null -> 0f
        editor.moving -> 1f
        else -> .64f
    }, spring(.92f, 340f), visibilityThreshold = .002f, label = "Wallpaper focus",
        finishedListener = { if (it == 0f) source.value = null })
    val covered by remember(amount) { derivedStateOf { amount.value >= 1f } }
    val opaque = image != null && editor?.framing == null && (picture == null || !picture.hasAlpha())
    Box(Modifier.fillMaxSize().drawWithContent {
        if (!opaque || !covered) drawContent()
    }) { HomeBackdrop(style, picture, privateMode, cacheArtwork = true) }
    if (image == null || editor?.framing != null) return
    Canvas(Modifier.fillMaxSize()) {
        val focus = amount.value.coerceIn(0f, 1f)
        if (focus > 0f) {
            val x = (this.size.width * .0175f * focus).roundToInt()
            val y = (this.size.height * .0175f * focus).roundToInt()
            drawImage(image, dstOffset = IntOffset(-x, -y),
                dstSize = IntSize(this.size.width.roundToInt() + 2 * x, this.size.height.roundToInt() + 2 * y),
                alpha = focus)
        }
    }
}

internal fun softWallpaper(
    window: IntSize, style: WallpaperStyle, photo: Bitmap?, privateMode: Boolean, density: Float, direction: LayoutDirection,
): ImageBitmap? {
    if (photo != null && (photo.isRecycled || photo.config == Bitmap.Config.HARDWARE)) return null
    val ratio = minOf(.38f / density, 336f / maxOf(window.width, window.height))
    val width = (window.width * ratio).roundToInt().coerceAtLeast(1)
    val height = (window.height * ratio).roundToInt().coerceAtLeast(1)
    val result = createBitmap(width, height)
    val local = density * ratio
    if (photo == null) {
        CanvasDrawScope().draw(Density(local), direction, androidx.compose.ui.graphics.Canvas(result.asImageBitmap()),
            Size(width.toFloat(), height.toFloat())) { drawWallpaper(style.artwork, privateMode) }
    } else {
        val factor = maxOf(width.toFloat() / photo.width, height.toFloat() / photo.height)
        val horizontal = if (direction == LayoutDirection.Ltr) style.horizontal else 100 - style.horizontal
        val x = (width - photo.width * factor) * horizontal / 100f
        val y = (height - photo.height * factor) * style.vertical / 100f
        val canvas = android.graphics.Canvas(result)
        canvas.drawBitmap(photo, null, RectF(x, y, x + factor * photo.width, y + factor * photo.height),
            Paint(Paint.FILTER_BITMAP_FLAG))
        canvas.drawARGB((style.shade * 2.55f).roundToInt(), 0, 0, 0)
    }
    val pixels = IntArray(width * height)
    result.getPixels(pixels, 0, width, 0, 0, width, height)
    softenPixels(pixels, width, height, (local * 23).roundToInt().coerceAtLeast(1))
    result.setPixels(pixels, 0, width, 0, 0, width, height)
    result.prepareToDraw()
    return result.asImageBitmap()
}
