package silverpoetry.rainium.window

import silverpoetry.rainium.design.LocalLiquidGlass
import silverpoetry.rainium.design.LocalGlassSource
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.design.R as Glyphs
import silverpoetry.rainium.design.BrowserSegments
import silverpoetry.rainium.design.FloatingIcon
import silverpoetry.rainium.design.FloatingSurface

/** One transient layer over one scrollable grid. A narrow window docks the
 * group switcher by the thumb. A tablet keeps every action above the cards. */
@Composable
internal fun BoxScope.OverviewChrome(
    tablet: Boolean, groups: List<String>, index: Int, group: (Int) -> Unit,
    addLabel: String, add: () -> Unit, restore: (() -> Unit)?, done: () -> Unit,
    selecting: Boolean, recent: Boolean, title: String, tools: @Composable () -> Unit,
    searching: Boolean, search: () -> Unit, query: String, change: (String) -> Unit, back: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val ink = colors.onSurface
    val fill = colors.tabletControl
    val track = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
    val create: @Composable () -> Unit = {
        FloatingSurface(Modifier.size(48.dp), fill) {
            Box(Modifier.fillMaxSize().clip(CircleShape).combinedClickable(
                role = Role.Button, onClick = add, onLongClick = restore,
                onLongClickLabel = if (restore == null) null else "最近关闭"),
                contentAlignment = Alignment.Center) {
                Icon(painterResource(Glyphs.drawable.ic_add), addLabel, Modifier.size(24.dp), tint = ink)
            }
        }
    }
    val finish: @Composable () -> Unit = {
        FloatingIcon(done) { Icon(painterResource(R.drawable.ic_check), "完成", Modifier.size(24.dp)) }
    }
    val find: @Composable () -> Unit = {
        IconButton(onClick = search) { Icon(painterResource(Glyphs.drawable.ic_search), "搜索标签页") }
    }
    val top = Modifier.align(Alignment.TopCenter).widthIn(max = 1320.dp).fillMaxWidth().then(track)
    val density = LocalDensity.current
    val span = (222.dp * density.fontScale).coerceIn(208.dp, 326.dp)
    if (recent || selecting) {
        Row(top, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OverviewGroup {
                IconButton(onClick = back) {
                    if (selecting) Icon(painterResource(R.drawable.ic_close), "退出选择")
                    else Icon(painterResource(Glyphs.drawable.ic_back), "返回")
                }
            }
            Text(title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium, color = ink)
            OverviewGroup { tools() }
        }
        return
    }
    if (searching) {
        Row(Modifier.align(Alignment.TopCenter).widthIn(max = 596.dp).fillMaxWidth().then(track),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val focus = remember { FocusRequester() }
            if (LocalGlassSource.current != null) {
                FloatingSurface(Modifier.weight(1f).height(48.dp), fill) {
                    Box(Modifier.fillMaxSize().clip(CircleShape), contentAlignment = Alignment.Center) {
                        LibrarySearch(query, "搜索标签页", Modifier.focusRequester(focus),
                            requestEditing = true, containerColor = androidx.compose.ui.graphics.Color.Transparent, change = change)
                    }
                }
            } else {
                Box(Modifier.weight(1f)) {
                    LibrarySearch(query, "搜索标签页", Modifier.focusRequester(focus), requestEditing = true, change = change)
                }
            }
            OverviewGroup { IconButton(onClick = back) { Icon(painterResource(R.drawable.ic_close), "取消搜索") } }
            LaunchedEffect(focus) { focus.requestFocus() }
        }
    } else if (tablet) {
        Box(top, contentAlignment = Alignment.Center) {
            OverviewGroup(Modifier.align(Alignment.CenterStart)) { tools() }
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 160.dp),
                contentAlignment = Alignment.Center) {
                BrowserSegments(groups, index, group, Modifier.width(minOf(span, maxWidth)))
            }
            Row(Modifier.align(Alignment.CenterEnd), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OverviewGroup { find() }
                create()
                finish()
            }
        }
    } else {
        Row(top, horizontalArrangement = Arrangement.SpaceBetween) {
            OverviewGroup { find() }
            OverviewGroup { tools() }
        }
    }
    if (!tablet && !searching) {
        val liquid = LocalLiquidGlass.current && LocalGlassSource.current != null
        val gap = if (liquid) 16.dp else 8.dp
        Row(Modifier.align(Alignment.BottomCenter).widthIn(max = span + 120.dp + gap * 2).fillMaxWidth().then(track),
            horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
            create()
            BrowserSegments(groups, index, group, Modifier.weight(1f))
            finish()
        }
    }
}

@Composable
private fun OverviewGroup(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    FloatingSurface(modifier.height(48.dp), MaterialTheme.colorScheme.tabletControl) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            Row(Modifier.clip(CircleShape), verticalAlignment = Alignment.CenterVertically) { content() }
        }
    }
}
