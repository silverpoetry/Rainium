package silverpoetry.rainium.window

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import silverpoetry.rainium.browser.ShortcutIcon
import silverpoetry.rainium.browser.ShortcutTone
import silverpoetry.rainium.browser.shortcutInitial
import silverpoetry.rainium.platform.HomeImages
import silverpoetry.rainium.platform.ShortcutPicture

internal val LocalShortcutStore = staticCompositionLocalOf<HomeImages?> { null }

internal data class ShortcutPalette(val name: String, val foreground: Color, val surface: Color)

internal fun ShortcutTone.palette() = when (this) {
    ShortcutTone.BLUE -> ShortcutPalette("蓝色", Color(0xff174b93), Color(0xffdce9ff))
    ShortcutTone.JADE -> ShortcutPalette("青色", Color(0xff105c51), Color(0xffd3f3e8))
    ShortcutTone.INDIGO -> ShortcutPalette("紫色", Color(0xff51408b), Color(0xffeae3ff))
    ShortcutTone.BERRY -> ShortcutPalette("莓红", Color(0xff8a3150), Color(0xffffdfe9))
    ShortcutTone.RUST -> ShortcutPalette("橘色", Color(0xff813c17), Color(0xffffe4cf))
    ShortcutTone.SLATE -> ShortcutPalette("灰色", Color(0xff34485d), Color(0xffe1e9f1))
}

@Composable
private fun picture(icon: ShortcutIcon.Picture, temporary: ShortcutPicture?): ShortcutPicture? {
    if (temporary?.icon == icon) return temporary
    val store = LocalShortcutStore.current ?: return null
    var image by remember(store, icon) { mutableStateOf<ShortcutPicture?>(null) }
    LaunchedEffect(store, icon) {
        image = withContext(Dispatchers.IO) { store.shortcut(icon) }
    }
    return image
}

/** One rendering path for pinned items, folders, the manage list and edit preview. */
@Composable
internal fun ShortcutFace(
    name: String, url: String?, icon: ShortcutIcon, size: Dp, temporary: ShortcutPicture? = null,
    elevation: Dp = 0.dp,
) {
    val tone = (icon as? ShortcutIcon.Letter)?.tone ?: remember(url) {
        val choices = ShortcutTone.entries
        choices[(url.hashCode() ushr 1) % choices.size]
    }
    val color = remember(tone) { tone.palette() }
    val photo = if (icon is ShortcutIcon.Picture) picture(icon, temporary) else null
    Surface(color = if (icon is ShortcutIcon.Letter) color.surface else Color(0xfffafbff),
        shape = RoundedCornerShape(size * .31f), shadowElevation = elevation, modifier = Modifier.size(size)) {
        Box(contentAlignment = Alignment.Center) {
            val initial = remember(name) { shortcutInitial(name) }
            val letter: @Composable () -> Unit = {
                Text(initial, color = color.foreground, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    fontSize = with(androidx.compose.ui.platform.LocalDensity.current) { (size * .48f).toSp() })
            }
            when {
                photo != null -> Image(photo.bitmap.asImageBitmap(), null, Modifier.size(size))
                icon is ShortcutIcon.Letter -> letter()
                else -> SiteIcon(url, Modifier.size(size * .68f), letter)
            }
        }
    }
}
