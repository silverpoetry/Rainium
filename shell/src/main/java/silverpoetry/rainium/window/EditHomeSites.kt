package silverpoetry.rainium.window

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.HomeLayout
import silverpoetry.rainium.browser.HomeSite
import silverpoetry.rainium.design.ReorderSlots
import silverpoetry.rainium.design.ReorderViewport
import silverpoetry.rainium.design.rememberReorderSlots
import silverpoetry.rainium.design.rememberReorderViewport
import silverpoetry.rainium.design.reorderViewport
import silverpoetry.rainium.design.R as Icons

/** The root list and the canvas each move a folder as one tile. Inside a folder only
 * its members can move. Both views edit one draft and preserve the parent scroll. */
@Composable
internal fun EditHomeSites(session: HomeEditSession) {
    val root = rememberReorderViewport()
    var active by remember { mutableStateOf<ReorderSlots?>(null) }
    val folder = session.folder
    val enabled = session.canAdjust && session.editing == null
    val controls = enabled && active?.motion?.active != true
    fun leave(toRoot: Boolean) {
        active?.motion?.settleNow()
        if (!enabled || active?.motion?.active == true) return
        session.show(if (toRoot) HomeSheet.SITES else null)
    }
    AdaptivePanel(folder ?: "快捷网站", { leave(false) }, gestures = controls) {
        BackHandler(enabled = folder != null && enabled) { leave(true) }
        val count = session.draft.sites.size
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 16.dp)) {
            HomeToolHeader(folder ?: "快捷网站", { leave(false) }, controls,
                back = if (folder == null) null else ({
                    IconButton({ leave(true) }, enabled = controls) {
                        Icon(painterResource(Icons.drawable.ic_back), "返回快捷网站")
                    }
                }), action = {
                    if (count < HomeLayout.MAX_SITES) IconButton({ session.editing = -1 }, enabled = controls) {
                        Icon(painterResource(Icons.drawable.ic_add), "添加网站")
                    } else Text("$count / $count", style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                })
            if (count == 0) Text("还没有快捷网站", Modifier.padding(12.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            else AnimatedContent(folder, transitionSpec = {
                (fadeIn(tween(160, delayMillis = 65)) togetherWith fadeOut(tween(90)))
                    .using(SizeTransform { _, _ -> tween(215) })
            }, label = "Shortcut folder") { path ->
                val current = path == folder
                val viewport = if (path == null) root else rememberReorderViewport()
                val layout = session.draft
                val rows = remember(layout.sites, path) {
                    if (path == null) layout.tiles()
                    else layout.sites.filter { it.folder == path }.map { listOf(it) }
                }
                val drag = rememberReorderSlots(rows.size, rows to path, vertical = true, viewport = viewport)
                if (current) SideEffect { active = drag }
                SiteRows(session, layout, path, rows, drag, viewport, enabled && current, current)
            }
        }
    }
}

@Composable
private fun SiteRows(
    session: HomeEditSession, source: HomeLayout, folder: String?, rows: List<List<HomeSite>>,
    drag: ReorderSlots, viewport: ReorderViewport, enabled: Boolean, current: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val move: (Int, Int) -> Unit = { from, to ->
        if (from != to && enabled && source == session.draft && folder == session.folder) {
            session.update(if (folder == null) source.moveTile(from, to) else source.moveInFolder(folder, from, to))
        }
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.surfaceContainerLowest)
        .then(if (current) Modifier else Modifier.clearAndSetSemantics {})
        .reorderViewport(viewport).padding(vertical = 4.dp)) {
        rows.forEachIndexed { index, group ->
            val site = group.first()
            val directory = folder == null && site.folder.isNotEmpty()
            val label = if (directory) site.folder else site.name
            key(directory, if (directory) label else site.url) {
                val lifted = drag.source == index
                Row(Modifier.fillMaxWidth().tileControl(index, drag, move.takeIf { rows.size > 1 }, enabled) {
                    if (directory) session.show(HomeSheet.SITES, label)
                    else session.editing = session.draft.sites.indexOf(site).takeIf { it >= 0 }
                }.then(if (lifted) Modifier.background(colors.secondaryContainer, RoundedCornerShape(18.dp))
                    else Modifier).heightIn(min = 68.dp).padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        if (directory) FolderIcon(group, session.pictures)
                        else ShortcutFace(site.name, site.url, site.icon, 40.dp,
                            site.pictureKey?.let { session.pictures[it] })
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium)
                        Text(if (directory) "${group.size} 个网站" else site.host,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    if (directory) Icon(painterResource(Icons.drawable.ic_arrow), null, Modifier.size(18.dp),
                        tint = colors.onSurfaceVariant)
                    if (rows.size > 1) Icon(painterResource(R.drawable.ic_handle), "拖动排序 " + label,
                        modifier = Modifier.size(48.dp).padding(12.dp), tint = colors.onSurfaceVariant)
                    else Spacer(Modifier.width(16.dp))
                }
            }
        }
    }
}
