package silverpoetry.rainium.window

import silverpoetry.rainium.design.browserVerticalScroll
import silverpoetry.rainium.design.BrowserDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.HomeBlock
import silverpoetry.rainium.browser.HomeLayout
import silverpoetry.rainium.browser.HomeSite
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.Layout
import silverpoetry.rainium.design.rememberReorderSlots
import silverpoetry.rainium.design.ReorderViewport
import silverpoetry.rainium.platform.ShortcutPicture

@Composable
internal fun SiteGrid(
    layout: HomeLayout, navigate: (String) -> Unit, move: ((Int, Int) -> Unit)?,
    pictures: Map<String, ShortcutPicture>, editor: HomeEditSession?, viewport: ReorderViewport, ink: Color,
) {
    val sites = layout.sites
    var folder by remember(sites) { mutableStateOf<String?>(null) }
    val tiles = remember(sites) { layout.tiles() }
    folder?.let { label ->
        BrowserDialog(onDismissRequest = { folder = null }, title = { Text(label) },
            bodyScrolls = true, text = {
                Column(Modifier.browserVerticalScroll(rememberScrollState())) {
                    for (item in remember(sites, label) { sites.filter { it.folder == label } }) {
                        Row(Modifier.fillMaxWidth().clickable { folder = null; navigate(item.url) }
                            .heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            ShortcutFace(item.name, item.url, item.icon, 36.dp, pictures[item.pictureKey])
                            Column {
                                Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(item.host, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }, confirmButton = { Action(onClick = { folder = null }) { Text("关闭") } })
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val minimum = 79.dp * density.fontScale.coerceIn(1f, 1.55f)
        val columns = (maxWidth / minimum).toInt().coerceIn(2, 6)
        val cell = maxWidth / columns
        val drag = rememberReorderSlots(tiles.size, sites to columns, viewport = viewport, elastic = true)
        if (editor != null) DisposableEffect(editor, drag) {
            editor.tileSlots = drag
            onDispose { if (editor.tileSlots === drag) editor.tileSlots = null }
        }
        val labels by androidx.compose.animation.core.animateFloatAsState(
            if (editor?.dragging == HomeBlock.SITES || drag.motion.active) 0f else 1f,
            androidx.compose.animation.core.spring(.92f, 520f), label = "Shortcut captions")
        // A wrapped caption sets the pitch of every row. Keep the compact home
        // caption independent of the theme's list typography and respect font scale.
        val labelStyle = MaterialTheme.typography.labelMedium.copy(
            fontSize = 12.sp, letterSpacing = 0.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium,
            shadow = if (ink != Color.White) null else with(density) { Shadow(Color(0xff09182c), Offset(0f, .7.dp.toPx()), 2.2.dp.toPx()) },
        )
        // One measured grid keeps a tile's composition and the same row pitch when
        // a long caption moves to a different row. No text pre-measure on startup.
        Layout(modifier = Modifier.fillMaxWidth(), content = {
            tiles.forEachIndexed { index, members ->
                val site = members.first()
                val label = site.folder.ifEmpty { site.name }
                key(site.folder, site.url) {
                    Column(Modifier.width(cell).tileControl(index, drag, move, onWallpaper = true,
                        keyboard = editor != null) {
                        when {
                            editor != null -> if (editor.canAdjust) editor.editTile(index, index)
                            site.folder.isEmpty() -> navigate(site.url)
                            else -> folder = site.folder
                        }
                    }.clip(RoundedCornerShape(16.dp)).padding(vertical = 5.dp, horizontal = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (site.folder.isNotEmpty()) FolderIcon(members, pictures)
                        else ShortcutFace(site.name, site.url, site.icon, 48.dp,
                            pictures[site.pictureKey], elevation = 1.dp)
                        Text(label, Modifier.graphicsLayer { alpha = labels }, style = labelStyle, textAlign = TextAlign.Center,
                            color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }) { content, constraints ->
            val cells = content.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
            val rowHeight = cells.maxOfOrNull { it.height } ?: 0
            val pitch = rowHeight + 8.dp.roundToPx()
            val rows = (cells.size + columns - 1) / columns
            val width = constraints.maxWidth
            val left = (columns - cells.size).coerceAtLeast(0) * width / (2 * columns)
            layout(width, rowHeight + (rows - 1).coerceAtLeast(0) * pitch) {
                cells.forEachIndexed { index, child ->
                    child.placeRelative(left + (index % columns) * width / columns, index / columns * pitch)
                }
            }
        }
    }
}

@Composable
internal fun FolderIcon(members: List<HomeSite>, pictures: Map<String, ShortcutPicture>) {
    Surface(Modifier.size(48.dp), shape = RoundedCornerShape(15.dp), color = Color(0xffe8eef5),
        shadowElevation = 1.dp) {
        Column(Modifier.padding(5.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            repeat(2) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    repeat(2) { column ->
                        val item = members.getOrNull(row * 2 + column)
                        if (item != null) ShortcutFace(item.name, item.url, item.icon, 18.dp, pictures[item.pictureKey])
                        else Spacer(Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
