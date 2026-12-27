package silverpoetry.rainium.window

import android.graphics.Bitmap
import android.view.TextureView
import androidx.core.graphics.get
import androidx.compose.runtime.*
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

internal data class MediaCard(val title: String, val site: String?, val cover: Bitmap?)

private val unsafe = Regex("[\\p{Cc}\\p{Cf}\\s]+")
private val link = Regex("""(?i)(?:[a-z][a-z0-9+.-]*://|www\.|data:|blob:|file:|[?&](?:token|key|sign)=)""")

private val generic = setOf("video", "video player", "播放", "播放器", "视频", "网页视频", "播放视频", "视频播放器")

internal fun mediaLabel(video: String?, page: String, site: String?): String =
    sequenceOf(video, page, site).filterNotNull().map { it.take(512).replace(unsafe, " ").trim() }
        .firstOrNull { it.isNotBlank() && it.lowercase() !in generic && !link.containsMatchIn(it) }
        ?.let { it.take(140).dropLastWhile(Char::isHighSurrogate) } ?: "视频"

// Sample only the decoder output, never the surrounding page. No network or disk path.
@Composable
internal fun rememberMediaCard(title: String, site: String?, texture: TextureView?, options: BrowserPreferences): MediaCard {
    if (!options[Option.DETAILS]) return MediaCard("视频", null, null)
    val cover = if (options[Option.ARTWORK] && texture != null) {
        produceState<Bitmap?>(null, texture) {
            for (wait in listOf(180L, 750L, 1600L)) {
                delay(wait)
                if (!texture.isAvailable || !texture.isShown || texture.width == 0 || texture.height == 0) continue
                val scale = 384f / maxOf(texture.width, texture.height).coerceAtLeast(384)
                val image = try {
                    texture.getBitmap((texture.width * scale).roundToInt().coerceAtLeast(1),
                        (texture.height * scale).roundToInt().coerceAtLeast(1))
                } catch (_: IllegalStateException) { null } ?: continue
                if (image.hasPicture()) {
                    value = image
                    break
                }
                image.recycle()
            }
        }.value
    } else null
    return MediaCard(title, site?.takeUnless { it == title }, cover)
}

private fun Bitmap.hasPicture(): Boolean {
    for (row in 1..6) for (col in 1..6) {
        val pixel = this[width * col / 7, height * row / 7]
        if (pixel ushr 24 != 0 && (pixel and 0x00e0e0e0) != 0) return true
    }
    return false
}
