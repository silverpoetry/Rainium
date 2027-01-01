package silverpoetry.rainium.window

import silverpoetry.rainium.design.LocalWallpaperInk
import silverpoetry.rainium.design.scrollSemantics
import silverpoetry.rainium.design.NamedIconButton
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.*
import silverpoetry.rainium.design.FloatingSurface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.design.R as Glyphs

/** The button follows a short row and stays reachable at the edge when tabs overflow.
 * Use integer pixels throughout so rounding cannot push the last item under the button. */
internal data class TabStripMeasure(val tab: Int, val run: Int) {
    companion object {
        fun fit(space: Int, count: Int, min: Int, max: Int): TabStripMeasure {
            require(min > 0 && max >= min && count >= 0)
            val room = space.coerceAtLeast(0)
            val visible = minOf(count, (room / min).coerceAtLeast(1))
            val width = (room / visible.coerceAtLeast(1)).coerceIn(min, max)
            return TabStripMeasure(width, (width * visible).coerceAtMost(room))
        }
    }
}

internal val TabletStripHeight = 48.dp
internal val TabletNavigationHeight = 52.dp

@Composable
internal fun AddTabletTab(mode: BrowsingMode, actions: BrowserActions, enabled: Boolean, inStrip: Boolean = false) {
    IconButton(onClick = { actions.run(BrowserCommand.newTab(mode)) }, enabled = enabled,
        modifier = Modifier.size(48.dp)) {
        Icon(painterResource(Glyphs.drawable.ic_add), if (mode == BrowsingMode.PRIVATE) "新建无痕标签页" else "新建标签页",
            Modifier.offset(y = if (inStrip) 3.dp else 0.dp).size(24.dp))
    }
}

@Composable
internal fun TabletTabs(state: WindowState, browser: BrowserWindow, actions: BrowserActions, fit: ToolbarFit) {
    val grouped = fit.tabletBar != null
    val ink = if (grouped) LocalWallpaperInk.current else null
    val hasAdd = fit.tabletBar?.newTab == true || grouped && fit.cells.any { it.command == BrowserCommand.NEW_TAB }
    val mode = state.selected?.mode ?: BrowsingMode.REGULAR
    val entries = remember(state.tabs, mode) { state.tabs.filter { it.mode == mode } }
    val privateMode = mode == BrowsingMode.PRIVATE
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val current = remember(entries, state.selected) { entries.indexOfFirst { it.id == state.selected?.id } }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = if (grouped) 10.dp else 8.dp),
        contentAlignment = if (grouped) Alignment.Center else Alignment.CenterStart) {
        val size = with(density) {
            val space = if (hasAdd) constraints.maxWidth else constraints.maxWidth - 48.dp.roundToPx()
            TabStripMeasure.fit(space, entries.size, 136.dp.roundToPx(),
                (if (grouped) 216.dp else 164.dp).roundToPx())
        }
        val visible = (size.run / size.tab).coerceAtLeast(1)
        val strip = key(mode) { rememberLazyListState((current - visible + 1).coerceAtLeast(0)) }
        LaunchedEffect(strip, current, size) {
            if (current < 0 || entries.size <= visible) return@LaunchedEffect
            val layout = strip.layoutInfo
            val item = layout.visibleItemsInfo.firstOrNull { it.index == current }
            if (item != null && item.offset >= 0 && item.offset + item.size <= size.run) return@LaunchedEffect
            val first = if (current <= strip.firstVisibleItemIndex) current else current - visible + 1
            strip.scrollToItem(first.coerceAtLeast(0))
        }
        if (grouped) {
            val width = with(density) { size.run.toDp() } + if (hasAdd) 0.dp else 48.dp
            FloatingSurface(Modifier.width(width).height(42.dp),
                colors.tabletControl) { Spacer(Modifier.fillMaxSize()) }
        }
        Row(Modifier.height(TabletStripHeight), verticalAlignment = Alignment.CenterVertically) {
            LazyRow(Modifier.width(with(density) { size.run.toDp() })
                .scrollSemantics(strip).selectableGroup(), state = strip) {
                itemsIndexed(entries, key = { _, tab -> tab.id.value }) { index, tab ->
                    val active = tab.id == state.selected?.id
                    val home = active && state.home
                    val emphasized = active || tab.id in state.highlighted
                    val title = if (home) "主页" else state.titles[tab.id].orEmpty().ifBlank {
                        state.origins[tab.id]?.label.orEmpty().ifBlank { "新标签页" }
                    }
                    val text = when {
                        emphasized -> ink ?: colors.onSurface
                        grouped -> (ink ?: colors.onSurface).copy(alpha = .80f)
                        else -> colors.onSurfaceVariant
                    }
                    val shape = if (grouped) RoundedCornerShape(24.dp)
                        else RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
                    Box(Modifier.width(with(density) { size.tab.toDp() }).height(TabletStripHeight)) {
                        // Paint feedback on the whole inset tab. Only the title owns
                        // selection input, so the adjacent close action remains independent.
                        val presses = remember { MutableInteractionSource() }
                        val inset = if (grouped) Modifier.padding(horizontal = 3.dp, vertical = 6.dp)
                            else Modifier.padding(top = 8.dp)
                        val fill = when {
                            !emphasized -> androidx.compose.ui.graphics.Color.Transparent
                            grouped -> text.copy(alpha = if (active) .15f else .07f)
                            active -> colors.surface
                            else -> colors.surfaceContainerHigh
                        }
                        Spacer(Modifier.matchParentSize().then(inset).clip(shape).background(fill)
                            .indication(presses, LocalIndication.current))
                        if (!emphasized && index > 0 && index - 1 != current && entries[index-1].id !in state.highlighted)
                            Spacer(Modifier.align(Alignment.CenterStart).offset(y = if (grouped) 0.dp else 3.dp).size(1.dp, 16.dp)
                                .background(colors.outlineVariant))
                        Row(Modifier.fillMaxSize().clip(shape), verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.weight(1f).fillMaxHeight()
                                .selectable(emphasized, interactionSource = presses, indication = null,
                                    role = Role.Tab) { browser.select(tab.id) }
                                .padding(start = if (grouped) 14.dp else 11.dp, top = if (grouped) 0.dp else 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                val origin = state.origins[tab.id]?.takeIf { !home && !privateMode }
                                if (tab.id in state.pinned) {
                                    Icon(Icons.Outlined.PushPin, "已固定", Modifier.size(16.dp), tint = text)
                                } else OriginIcon(origin, Modifier.size(16.dp)) {
                                    Icon(painterResource(if (home) Glyphs.drawable.ic_home else R.drawable.ic_page),
                                        null, Modifier.size(16.dp), tint = if (active && !grouped) colors.primary else text)
                                }
                                Text(title, color = text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp,
                                        fontWeight = if (emphasized) FontWeight.Medium else FontWeight.Normal))
                            }
                            NamedIconButton("关闭 " + title, { actions.closeTabs(setOf(tab.id)) }, modifier = Modifier.width(42.dp).clip(androidx.compose.foundation.shape.CircleShape)) {
                                Icon(painterResource(R.drawable.ic_close), null,
                                    Modifier.offset(y = if (grouped) 0.dp else 3.dp).size(if (grouped) 14.dp else 16.dp), tint = ink ?: colors.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            if (!hasAdd) AddTabletTab(mode, actions, enabled = true, inStrip = !grouped)
        }
    }
}
