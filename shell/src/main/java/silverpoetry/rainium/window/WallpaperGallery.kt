package silverpoetry.rainium.window

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.platform.HomeImages
import silverpoetry.rainium.feature.search.R as SearchIcons

private fun WallpaperSet.label(night: Boolean) = when (this) {
    WallpaperSet.DUSK -> if (night) "夜航" else "暮雨"
    WallpaperSet.MOUNTAINS -> "远山"
}

private fun WallpaperStyle.label(night: Boolean) = when {
    picture == null -> artwork.label(night)
    credit.isNotBlank() -> "必应"
    else -> "自定义"
}

/** Preview both modes without opening a tab, requesting online artwork or
 * reading any browsing content. These small decodes never evict the live home. */
@Composable
internal fun WallpaperGallery(session: HomeEditSession, store: HomeImages, clearError: () -> Unit,
    openBing: () -> Unit, openPicker: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val enabled = !session.busy
    val style = session.draft.style
    val night = session.editingPrivate
    val active = style.wallpaper(night)
    val window = LocalWindowInfo.current.containerSize
    val aspect = (window.width.toFloat() / window.height.coerceAtLeast(1)).coerceIn(.46f, 1.8f)
    val now = remember { LocalDateTime.now() }
    val shape = RoundedCornerShape(24.dp)
    Row(Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally)) {
        for (privateMode in listOf(false, true)) key(privateMode) {
            val current = style.wallpaper(privateMode)
            val selected = privateMode == night
            val photo = rememberWallpaper(store, current, WallpaperSize(440, 540), session.image(current),
                cacheForDisplay = false)
            val name = if (privateMode) "无痕" else "普通"
            Column(Modifier.weight(1f, fill = false).widthIn(max = if (aspect < .8f) 136.dp else 228.dp)
                .clip(shape).semantics { stateDescription = current.label(privateMode) }
                .selectable(selected, enabled = enabled, role = Role.Tab) {
                    session.editingPrivate = privateMode
                    clearError()
                }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.fillMaxWidth().aspectRatio(aspect)
                    .then(if (selected) Modifier.border(2.5.dp, colors.primary, shape) else Modifier)
                    .padding(5.dp).clip(RoundedCornerShape(19.dp)).background(colors.surfaceContainerHigh)) {
                    if (photo.ready && (current.picture == null || photo.image != null)) {
                        WallpaperSample(current, photo.image, privateMode, style, now.takeIf {
                            HomeBlock.CLOCK !in session.draft.hidden
                        })
                    } else if (photo.ready) {
                        Text("图片不可用", Modifier.align(Alignment.Center), style = MaterialTheme.typography.labelSmall)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    val ink = if (selected) colors.primary else colors.onSurface
                    Icon(if (privateMode) Icons.Outlined.VisibilityOff else Icons.Outlined.Home, null,
                        Modifier.size(17.dp), tint = ink)
                    Text(name, color = ink, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }

    EditorGroup {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly) {
            for (artwork in WallpaperSet.entries) {
                val selected = active.picture == null && active.artwork == artwork
                WallpaperSource(artwork.label(night), selected, enabled, {
                    session.applyWallpaper(WallpaperStyle(artwork = artwork))
                    clearError()
                }) {
                    WallpaperSample(WallpaperStyle(artwork = artwork), null, night, style)
                }
            }
            WallpaperSource("必应", active.credit.isNotEmpty(), enabled, openBing) {
                Box(Modifier.fillMaxSize().background(Color.White), contentAlignment = Alignment.Center) {
                    Icon(painterResource(SearchIcons.drawable.search_bing), null, Modifier.size(35.dp), tint = Color.Unspecified)
                }
            }
            WallpaperSource("自定义", active.picture != null && active.credit.isEmpty(), enabled, openPicker) {
                Box(Modifier.fillMaxSize().background(colors.primaryContainer), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.AddPhotoAlternate, null, Modifier.size(26.dp), tint = colors.primary)
                }
            }
        }
    }
}

@Composable
private fun RowScope.WallpaperSource(label: String, selected: Boolean, enabled: Boolean,
    choose: () -> Unit, preview: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
        .selectable(selected, enabled = enabled, role = Role.Button, onClick = choose).padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.widthIn(max = 60.dp).fillMaxWidth().aspectRatio(1f)) {
            Box(Modifier.matchParentSize().padding(3.dp).clip(RoundedCornerShape(15.dp))) { preview() }
            if (selected) Box(Modifier.align(Alignment.BottomEnd).size(21.dp).background(colors.primary, CircleShape)
                .border(2.dp, colors.surfaceContainerLowest, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Check, null, Modifier.size(13.dp), tint = colors.onPrimary)
            }
        }
        Text(label, color = if (selected) colors.primary else colors.onSurface,
            style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Draw the actual adaptive art, with density scaled to the miniature display.
 * No second clock receiver, browser surface or glass layer is mounted. */
@Composable
private fun WallpaperSample(wallpaper: WallpaperStyle, image: Bitmap?, night: Boolean,
    style: HomeStyle, now: LocalDateTime? = null) {
    val window = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize().clearAndSetSemantics {}) {
        val scale = constraints.maxWidth.toFloat() / window.width.coerceAtLeast(1)
        if (scale <= 0f) return@BoxWithConstraints
        CompositionLocalProvider(LocalDensity provides Density(density.density * scale)) {
            HomeBackdrop(wallpaper, image, night)
        }
        if (now != null) {
            val size = (style.clockSize * scale / density.fontScale).sp
            val time = remember(now) { now.format(DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)) }
            val date = remember(now) { now.format(DateTimeFormatter.ofPattern("M月d日  EEEE", Locale.SIMPLIFIED_CHINESE)) }
            val shadow = Shadow(Color(0x66000000), blurRadius = 4f)
            Column(Modifier.align(Alignment.TopCenter).padding(top = maxHeight * .15f),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(time, color = Color.White, fontFamily = style.face.family,
                    fontWeight = if (style.face == ClockFace.MODERN) FontWeight.Medium else FontWeight.Normal,
                    fontSize = size, lineHeight = size * 1.2f, letterSpacing = 0.sp,
                    style = MaterialTheme.typography.titleLarge.copy(shadow = shadow), maxLines = 1)
                if (this@BoxWithConstraints.maxHeight > 160.dp) Text(date, color = Color.White, fontSize = (7f / density.fontScale).sp,
                    lineHeight = (10f / density.fontScale).sp, style = MaterialTheme.typography.labelSmall.copy(shadow = shadow),
                    maxLines = 1)
            }
        }
    }
}
