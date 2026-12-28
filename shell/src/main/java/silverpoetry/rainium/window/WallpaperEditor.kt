package silverpoetry.rainium.window

import silverpoetry.rainium.design.PreferenceSlider
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Brightness6
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.WallpaperCrop
import kotlin.math.roundToInt

@Composable
internal fun WallpaperControls(session: HomeEditSession, height: androidx.compose.ui.unit.Dp) {
    val style = session.framing ?: return
    BackHandler { session.finishFraming(false) }
    HomeEditActions(height, true, "完成", { session.finishFraming(false) },
        { session.finishFraming(true) }) { icons ->
        if (!icons) Icon(Icons.Outlined.Brightness6, null, Modifier.size(19.dp))
        PreferenceSlider(style.shade.toFloat(), { session.framing = style.copy(shade = it.roundToInt()) },
            modifier = Modifier.weight(1f).semantics {
                contentDescription = "壁纸压暗程度"
                stateDescription = style.shade.toString() + "%"
            },
            range = 0f..80f)
        Text(style.shade.toString() + "%", style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
internal fun WallpaperPan(session: HomeEditSession, bitmap: Bitmap?) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val crop = remember(width, height, bitmap) {
            if (bitmap == null || width == 0 || height == 0) null
            else WallpaperCrop(width, height, bitmap.width, bitmap.height)
        }
        fun shift(x: Float, y: Float): Boolean {
            val start = session.framing ?: return false
            session.framing = crop?.pan(start, x, y) ?: return false
            return true
        }
        Spacer(Modifier.matchParentSize().semantics {
            contentDescription = "壁纸位置"
            customActions = when {
                crop == null -> emptyList()
                crop.overflowX > 0 -> listOf(
                    CustomAccessibilityAction("向左移动") { shift(-crop.overflowX / 10f, 0f) },
                    CustomAccessibilityAction("向右移动") { shift(crop.overflowX / 10f, 0f) })
                crop.overflowY > 0 -> listOf(
                    CustomAccessibilityAction("向上移动") { shift(0f, -crop.overflowY / 10f) },
                    CustomAccessibilityAction("向下移动") { shift(0f, crop.overflowY / 10f) })
                else -> emptyList()
            }
        }.pointerInput(session, crop) {
            var start = session.framing
            var delta = Offset.Zero
            detectDragGestures(
                onDragStart = { start = session.framing; delta = Offset.Zero },
                onDragCancel = { if (session.framing != null) session.framing = start },
            ) { change, distance ->
                change.consume()
                delta += distance
                val initial = start
                if (initial != null && crop != null && session.framing != null) {
                    session.framing = crop.pan(initial, delta.x, delta.y)
                }
            }
        })
        if (bitmap == null) Surface(Modifier.align(Alignment.Center), shape = MaterialTheme.shapes.medium) {
            Text("壁纸不可用，请重新选择", Modifier.padding(16.dp))
        }
    }
}
