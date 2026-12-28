package silverpoetry.rainium.window

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.ToolbarKind
import silverpoetry.rainium.design.FloatingIcon
import silverpoetry.rainium.design.FloatingSurface

/** The top and bottom rails stay outside the canvas. Moving either a single
 * shortcut or a group quiets the entire chrome without a viewport resize. */
@Composable
private fun Modifier.homeTools(visible: Boolean, top: Boolean): Modifier {
    val state = remember { MutableTransitionState(false) }
    state.targetState = visible
    val motion = rememberTransition(state, label = "Home tools")
    val reveal by motion.animateFloat(transitionSpec = { spring(.93f, 450f) },
        label = "Home controls") { if (it) 1f else 0f }
    return graphicsLayer {
        alpha = reveal.coerceIn(0f, 1f)
        translationY = (if (top) -8f else 14f) * density * (1f - reveal)
    }
}

@Composable
internal fun TabletHomeEditor(commands: HomeEditCommands, stacked: Boolean, modifier: Modifier) {
    val session = commands.session
    if (stacked || session.framing != null || session.failed) {
        Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            HomeEditHeader(commands, Modifier, top = false)
            HomeEditor(commands, ToolbarKind.TABLET)
        }
    } else {
        Box(modifier.widthIn(max = 626.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
            HomeEditHeader(commands, Modifier, top = false)
            Box(Modifier.padding(horizontal = 118.dp)) { HomeEditor(commands, ToolbarKind.TABLET) }
        }
    }
}

@Composable
internal fun HomeEditHeader(commands: HomeEditCommands, modifier: Modifier, top: Boolean = true) {
    val session = commands.session
    val preview = session.framing
    val colors = MaterialTheme.colorScheme
    if (preview != null) {
        FloatingSurface(modifier, colors.surface) {
            Row(Modifier.height(48.dp).padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CropFree, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("拖动调整", Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                TextButton(onClick = { session.framing = preview.copy(horizontal = 50, vertical = 50) }) {
                    Text("居中", maxLines = 1)
                }
            }
        }
        return
    }
    if (!session.toolsReady) {
        Spacer(modifier.fillMaxWidth().height(48.dp).semantics {
            liveRegion = LiveRegionMode.Polite
            contentDescription = "松开放置"
        })
        return
    }
    val moving = session.moving
    val covered = session.sheet != null || session.editing != null
    val hint = if (session.dragging != null) "松开放置" else "移动网站"
    val accessibility = if (covered) Modifier.clearAndSetSemantics {} else if (!moving) Modifier else Modifier.clearAndSetSemantics {
        liveRegion = LiveRegionMode.Polite
        contentDescription = hint
    }
    Box(modifier.fillMaxWidth().height(48.dp).then(accessibility)) {
        Row(Modifier.fillMaxSize().padding(horizontal = 12.dp).homeTools(!moving && !covered, top = top),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FloatingIcon(commands.close, enabled = !session.busy) {
                Icon(Icons.Outlined.Close, "取消", Modifier.size(22.dp))
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                if (session.failed) Surface(shape = CircleShape, color = colors.errorContainer) {
                    Text("保存失败", Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            FloatingIcon(session::undo, enabled = session.canAdjust && session.canUndo) {
                Icon(Icons.AutoMirrored.Outlined.Undo, "撤销", Modifier.size(22.dp))
            }
            FloatingIcon(commands.save, enabled = !session.busy) {
                if (session.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Icon(Icons.Outlined.Check, "保存")
            }
        }
    }
}

@Composable
internal fun HomeEditor(commands: HomeEditCommands, kind: ToolbarKind) {
    val session = commands.session
    val height = if (kind == ToolbarKind.TABLET) TabletNavigationHeight else NavigationRowHeight
    if (session.framing != null) {
        WallpaperControls(session, height)
        return
    }
    BackHandler { commands.close() }
    if (!session.toolsReady) {
        Spacer(Modifier.fillMaxWidth().height(height))
        return
    }
    val moving = session.moving || session.sheet != null || session.editing != null
    Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
        val accessible = if (moving) Modifier.clearAndSetSemantics {} else Modifier
        FloatingSurface(Modifier.padding(horizontal = 14.dp).widthIn(max = 346.dp).fillMaxWidth()
            .then(accessible).homeTools(!moving, top = false), MaterialTheme.colorScheme.surface) {
            BoxWithConstraints(Modifier.height(50.dp).padding(horizontal = 4.dp)) {
                val labelWidth = with(LocalDensity.current) { MaterialTheme.typography.labelLarge.fontSize.toDp() * 2 }
                val showIcons = maxWidth / 3 >= labelWidth + 40.dp
                val showText = maxWidth / 3 >= labelWidth + 12.dp
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    HomeTool("组件", Icons.Outlined.Widgets, showIcons, showText, session, HomeSheet.BLOCKS)
                    HomeTool("网站", Icons.Outlined.Language, showIcons, showText, session, HomeSheet.SITES)
                    HomeTool("壁纸", Icons.Outlined.Wallpaper, showIcons, showText, session, HomeSheet.WALLPAPER)
                }
            }
        }
    }
}

/** Home changes remain in the draft. Collapsing a tool never saves the page. */
@Composable
internal fun HomeToolHeader(
    title: String, dismiss: () -> Unit, enabled: Boolean,
    back: (@Composable () -> Unit)? = null, action: (@Composable () -> Unit)? = null,
) {
    val close = LocalPanelClose.current ?: dismiss
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        back?.invoke()
        Text(title, Modifier.weight(1f).padding(start = if (back == null) 12.dp else 0.dp)
            .semantics { heading() }, style = MaterialTheme.typography.titleLarge.copy(
            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        action?.invoke()
        IconButton(onClick = close, enabled = enabled) {
            Icon(Icons.Outlined.KeyboardArrowDown, "收起面板")
        }
    }
}

@Composable
private fun RowScope.HomeTool(
    label: String, icon: ImageVector, showIcon: Boolean, showText: Boolean, session: HomeEditSession, sheet: HomeSheet,
) {
    TextButton(onClick = { if (session.canAdjust) session.show(sheet) },
        enabled = !session.busy, modifier = Modifier.weight(1f).fillMaxHeight(),
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        contentPadding = PaddingValues(0.dp)) {
        if (showIcon || !showText) Icon(icon, if (showText) null else label, Modifier.size(20.dp))
        if (showIcon && showText) Spacer(Modifier.width(6.dp))
        if (showText) Text(label, maxLines = 1)
    }
}
