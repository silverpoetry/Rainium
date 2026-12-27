package silverpoetry.rainium.feature.search

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.search.Engine
import silverpoetry.rainium.search.EngineIcons
import silverpoetry.rainium.search.SearchCatalog

fun loadSearchIcons(catalog: SearchCatalog, icons: EngineIcons): Map<String, android.graphics.Bitmap> =
    catalog.engines.filterNot { it.builtIn }.mapNotNull { engine ->
        try {
            icons.read(engine)?.let(IconImage::decode)?.let { engine.id to it }
        } catch (_: java.io.IOException) { null }
    }.toMap()

@Composable
fun SearchIcons(images: Map<String, android.graphics.Bitmap>, content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalIcons provides images, content = content)
}

internal val LocalIcons = compositionLocalOf<Map<String, android.graphics.Bitmap>> { emptyMap() }

@Composable
internal fun Badge(engine: Engine) = EngineBadge(engine)

@Composable
fun EngineBadge(engine: Engine, compact: Boolean = false) {
    val custom = LocalIcons.current[engine.id]
    val icon = when (engine.id) {
        "google" -> R.drawable.search_google
        "bing" -> R.drawable.search_bing
        "baidu" -> R.drawable.search_baidu
        else -> null
    }
    val colors = MaterialTheme.colorScheme
    val background = if (icon == null && custom == null) colors.secondaryContainer else Color.White
    Box(Modifier.size(if (compact) 24.dp else 38.dp).background(background, CircleShape), contentAlignment = Alignment.Center) {
        if (icon != null) {
            Image(painterResource(icon), null, Modifier.size(if (compact) 18.dp else 26.dp))
        } else if (custom != null) {
            Image(custom.asImageBitmap(), null, Modifier.size(if (compact) 20.dp else 30.dp).clip(RoundedCornerShape(8.dp)))
        } else {
            Text(String(Character.toChars(engine.name.codePointAt(0))).uppercase(), maxLines = 1,
                color = colors.onSecondaryContainer, style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold)
        }
    }
}
