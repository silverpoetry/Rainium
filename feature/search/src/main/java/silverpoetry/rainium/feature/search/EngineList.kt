package silverpoetry.rainium.feature.search

import silverpoetry.rainium.design.CommandMenu
import silverpoetry.rainium.design.CommandItem
import silverpoetry.rainium.design.CommandDivider
import androidx.compose.material.icons.Icons as MenuIcons
import androidx.compose.material.icons.outlined.*
import androidx.compose.foundation.ScrollState
import silverpoetry.rainium.design.ScrollWhileDragging
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import silverpoetry.rainium.design.ReorderMotion
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import silverpoetry.rainium.design.R
import silverpoetry.rainium.design.SettingDivider
import silverpoetry.rainium.search.SearchCatalog
import java.net.URI

@Composable
internal fun EngineList(
    catalog: SearchCatalog,
    save: (SearchCatalog) -> Unit,
    open: (String, String?) -> Unit,
    scroll: ScrollState,
    viewport: ClosedFloatingPointRange<Float>,
    motion: ReorderMotion,
) {
    val items = catalog.engines
    val icons = LocalIcons.current
    val density = LocalDensity.current
    var drag by remember(catalog) { mutableStateOf<ReorderDrag?>(null) }
    val divider = with(density) { 1.dp.roundToPx() }
    fun position(active: ReorderDrag) {
        motion.follow(Offset(0f, active.translation(active.from, scroll.value)))
        val destination = active.target(scroll.value)
        if (destination != motion.target) {
            motion.preview(destination) { Offset(0f, active.translation(it, scroll.value)) }
        }
    }
    fun finish(active: ReorderDrag) {
        val to = active.target(scroll.value)
        drag = null
        motion.finish(Offset(0f, (to - active.from) * active.pitch.toFloat())) {
            if (active.from != to) save(catalog.move(items[active.from].id, to))
        }
    }
    ScrollWhileDragging(scroll, motion, { edge -> drag?.scrollFactor(viewport, edge) }) {
        drag?.let(::position)
    }
    items.forEachIndexed { index, item ->
        key(item.id) {
            var menu by remember { mutableStateOf(false) }
            var top by remember { mutableFloatStateOf(0f) }
            var height by remember { mutableIntStateOf(1) }
            val last = items.lastIndex
            val active = motion.source == index
            fun start() = ReorderDrag(index, last, height + divider, top + height / 2f, scroll.value)
            fun shift(direction: Int) {
                if (!motion.pick(index)) return
                val next = start().move(direction * (height + divider).toFloat())
                motion.preview(next.target(scroll.value)) { Offset(0f, next.translation(it, scroll.value)) }
                finish(next)
            }
            Surface(Modifier.fillMaxWidth().onGloballyPositioned {
                top = it.positionInWindow().y
                height = it.size.height
            }.zIndex(if (active) 1f else 0f).graphicsLayer {
                translationY = motion.offset(index).y
            },
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                shadowElevation = if (active) 6.dp else 0.dp) {
                Row(Modifier.padding(start = 16.dp, end = 4.dp).heightIn(min = 72.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Badge(item)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                        Text(remember(item) { URI.create(item.template.replace("%s", "x")).host },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Box {
                        IconButton(onClick = { menu = true }) {
                            Icon(painterResource(R.drawable.ic_more), item.name + "选项")
                        }
                        CommandMenu(menu, { menu = false }) {
                            fun act(action: () -> Unit) { menu = false; action() }
                            CommandItem("设为默认", MenuIcons.Outlined.Search, enabled = catalog.global != item.id) {
                                act { save(catalog.copy(global = item.id)) }
                            }
                            CommandItem("用于主页", MenuIcons.Outlined.Home, enabled = catalog.home != item.id) {
                                act { save(catalog.copy(home = item.id)) }
                            }
                            if (index > 0) CommandItem("上移", MenuIcons.Outlined.ArrowUpward) {
                                act { shift(-1) }
                            }
                            if (index < last) CommandItem("下移", MenuIcons.Outlined.ArrowDownward) {
                                act { shift(1) }
                            }
                            if (!item.builtIn) {
                                CommandDivider()
                                CommandItem("编辑", MenuIcons.Outlined.Edit) { act { open("edit", item.id) } }
                                CommandItem(if (item.id in icons) "更换图标" else "选择图标", MenuIcons.Outlined.Image) {
                                    act { open("pick", item.id) }
                                }
                                if (item.id in icons) CommandItem("移除图标", MenuIcons.Outlined.HideImage) {
                                    act { open("clear", item.id) }
                                }
                                CommandItem("删除", MenuIcons.Outlined.DeleteOutline, destructive = true) {
                                    act { open("delete", item.id) }
                                }
                            }
                        }
                    }
                    Box(Modifier.size(48.dp).clearAndSetSemantics {
                        contentDescription = "拖动 " + item.name
                        customActions = buildList {
                            if (index > 0) add(CustomAccessibilityAction("上移") { shift(-1); true })
                            if (index < last) add(CustomAccessibilityAction("下移") { shift(1); true })
                        }
                    }.pointerInput(catalog, scroll) {
                        detectDragGestures(
                            onDragStart = { if (motion.pick(index)) drag = start() },
                            onDragCancel = {
                                if (index == motion.source) {
                                    drag = null
                                    motion.cancel()
                                }
                            },
                            onDragEnd = { if (index == motion.source) drag?.let(::finish) },
                        ) { change, delta ->
                            if (index == motion.source && !motion.settling) {
                                change.consume()
                                drag = drag?.move(delta.y)?.also(::position)
                            }
                        }
                    }, contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_drag), "拖动排序", tint = MaterialTheme.colorScheme.outline)
                    }
                }
            }
            SettingDivider()
        }
    }
}
