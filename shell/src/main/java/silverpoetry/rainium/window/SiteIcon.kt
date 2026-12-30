package silverpoetry.rainium.window

import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import silverpoetry.rainium.browser.IconOrigin
import silverpoetry.rainium.platform.SiteIcons

internal val LocalSiteIcons = staticCompositionLocalOf<SiteIcons?> { null }

@Composable
internal fun SiteIcon(url: String?, modifier: Modifier, fallback: @Composable () -> Unit) {
    val store = LocalSiteIcons.current
    val origin = remember(url, store) { if (url == null || store == null) null else IconOrigin.from(url) }
    OriginIcon(origin, modifier, fallback)
}

@Composable
internal fun OriginIcon(origin: IconOrigin?, modifier: Modifier, fallback: @Composable () -> Unit) {
    val store = LocalSiteIcons.current
    if (origin == null || store == null) {
        fallback()
        return
    }
    var image by remember(origin, store) { mutableStateOf(store.cached(origin)) }
    DisposableEffect(origin, store) {
        val registration = store.observe(origin) { image = it }
        onDispose { registration.close() }
    }
    val current = image
    if (current == null) fallback() else Image(remember(current) { current.asImageBitmap() }, null,
        modifier.clip(RoundedCornerShape(percent = 20)))
}
