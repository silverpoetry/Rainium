package silverpoetry.rainium.window

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import silverpoetry.rainium.downloads.*

private val thumbnailIO = Dispatchers.IO.limitedParallelism(2)

@Composable
internal fun DownloadArtwork(item: Transfer, kind: DownloadFileKind, previews: DownloadPreviews?,
    size: Dp = 42.dp) {
    val type = kind.preview
    val edge = with(LocalDensity.current) { size.roundToPx() }
    // A changed file or mode must drop the old image before the next frame.
    val image = if (previews != null && type != null && item.state == TransferState.COMPLETE &&
        item.key !is TransferKey.Previous && item.key !is TransferKey.Browser) {
        key(previews, item.key, item.name, item.modifiedMillis, item.length, type, edge) {
            produceState(previews.cached(item, type, edge)) {
                if (value == null) value = withContext(thumbnailIO) { previews.load(item, type, edge) }
            }.value
        }
    } else null
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < 0.45f
    val ink = when (kind.icon) {
        Icons.Outlined.PictureAsPdf -> if (dark) Color(0xFFFFA09C) else Color(0xFFBB343A)
        Icons.Outlined.FolderZip -> if (dark) Color(0xFFFFD16E) else Color(0xFF956011)
        Icons.Outlined.Android -> if (dark) Color(0xFF82D9AB) else Color(0xFF167347)
        Icons.Outlined.Extension -> if (dark) Color(0xFFC0B1FF) else Color(0xFF6654AF)
        Icons.Outlined.MusicNote -> if (dark) Color(0xFFFFACCA) else Color(0xFFAE3866)
        else -> colors.onSurfaceVariant
    }
    val background = if (image != null || ink == colors.onSurfaceVariant) colors.surfaceContainer
        else ink.copy(alpha = if (dark) 0.18f else 0.10f)
    Surface(shape = RoundedCornerShape(if (size > 60.dp) 19.dp else 11.dp),
        color = background, contentColor = ink) {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            if (image == null) Icon(kind.icon, null, Modifier.size(size * .52f))
            else {
                val inset = if (type == PreviewType.PACKAGE) size * .08f else 0.dp
                Image(image.asImageBitmap(), null, Modifier.fillMaxSize().padding(inset),
                    contentScale = if (size > 60.dp) ContentScale.Fit else ContentScale.Crop)
                if (type == PreviewType.VIDEO) {
                    Surface(Modifier.align(Alignment.BottomEnd).padding(3.dp), shape = RoundedCornerShape(50),
                        color = Color.Black.copy(alpha = .62f)) {
                        Icon(Icons.Outlined.PlayArrow, null, Modifier.size(14.dp), tint = Color.White)
                    }
                }
            }
        }
    }
}
