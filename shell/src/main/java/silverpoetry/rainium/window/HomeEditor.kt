package silverpoetry.rainium.window

import silverpoetry.rainium.design.browserVerticalScroll
import silverpoetry.rainium.design.ActionStyle
import silverpoetry.rainium.design.BrowserButton
import silverpoetry.rainium.design.ReorderSlots
import silverpoetry.rainium.design.LocalMiuix
import silverpoetry.rainium.design.MiuixPreferenceGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.platform.HomeImages
import silverpoetry.rainium.platform.ShortcutPicture
import silverpoetry.rainium.platform.BingPictureSource
import java.io.IOException

internal enum class HomeSheet { BLOCKS, SITES, STYLE }

internal class HomeEditSession(initial: HomeLayout) {
    // A pending touch may outlive the first drawing pass, never an editor.
    val pickupKey = Any()
    var toolsReady by mutableStateOf(true)
    var draft by mutableStateOf(initial)
        private set
    var replacement by mutableStateOf<android.graphics.Bitmap?>(null)
        private set
    var framing by mutableStateOf<HomeStyle?>(null)
    var framingImage by mutableStateOf<android.graphics.Bitmap?>(null)
        private set
    var sheet by mutableStateOf<HomeSheet?>(null)
        private set
    var folder by mutableStateOf<String?>(null)
        private set
    var editing by mutableStateOf<Int?>(null)
    var busy by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var dragging by mutableStateOf<HomeBlock?>(null)
        private set
    var tileSlots by mutableStateOf<ReorderSlots?>(null)
    var restorePlacement: ((HomeLayout, () -> Unit) -> Boolean)? = null
    val moving get() = dragging != null || tileSlots?.motion?.active == true
    val canAdjust get() = !busy && !moving
    private val history = mutableStateListOf<HomeLayout>()
    val pictures = mutableStateMapOf<String, ShortcutPicture>()

    fun show(sheet: HomeSheet?, group: String? = null) {
        this.sheet = sheet
        folder = group?.takeIf { name ->
            sheet == HomeSheet.SITES && name.isNotEmpty() && draft.sites.any { it.folder == name }
        }
    }

    fun editSite(layout: HomeLayout, photo: ShortcutPicture?) {
        if (photo != null) pictures[photo.icon.key] = photo
        update(layout)
        if (folder != null && layout.sites.none { it.folder == folder }) folder = null
        val keep = history.flatMapTo(mutableSetOf()) { it.pictureKeys } + draft.pictureKeys
        pictures.keys.toList().filterNot { it in keep }.forEach { pictures.remove(it) }
        editing = null
    }
    val canUndo get() = history.isNotEmpty()

    fun editTile(from: Int, to: Int) {
        val tiles = draft.tiles()
        if (from !in tiles.indices || to !in tiles.indices) return
        if (from != to) update(draft.moveTile(from, to))
        else {
            val tile = tiles[from].first()
            // A direct tile edit returns to the grid. List edits keep their existing sheet.
            if (tile.folder.isEmpty()) editing = draft.sites.indexOf(tile)
            else show(HomeSheet.SITES, tile.folder)
        }
    }

    fun startFraming(style: HomeStyle = draft.style, image: android.graphics.Bitmap? = null) {
        show(null)
        framingImage = image
        framing = style
    }

    fun finishFraming(accept: Boolean) {
        val style = framing ?: return
        if (accept) applyStyle(style, framingImage ?: replacement)
        framing = null
        framingImage = null
    }

    fun inspect(block: HomeBlock) {
        show(when (block) {
            HomeBlock.CLOCK -> HomeSheet.STYLE
            HomeBlock.SITES -> HomeSheet.SITES
            HomeBlock.SEARCH -> HomeSheet.BLOCKS
        })
    }

    fun resetPlacement(kind: ToolbarKind) {
        if (!canAdjust) return
        val before = draft
        val after = before.resetPlacement(kind)
        if (before == after) return
        show(null)
        val commit = { if (before == draft) update(after) }
        if (restorePlacement?.invoke(after, commit) != true) commit()
    }

    fun begin(block: HomeBlock) {
        dragging = block
    }

    fun finish(block: HomeBlock, placement: HomeLayout?) {
        if (dragging != block) return
        dragging = null
        if (placement != null) update(placement)
    }

    fun update(next: HomeLayout) {
        if (next == draft) return
        if (history.size >= 24) history.removeAt(0)
        history.add(draft)
        draft = next
        failed = false
    }

    fun applyStyle(next: HomeStyle, bitmap: android.graphics.Bitmap?) {
        if (next.picture != draft.style.picture) {
            // Keep at most one imported full-size bitmap alive.
            if (replacement != null) history.clear()
            else history.add(draft)
            replacement = bitmap
            draft = draft.copy(style = next)
        } else update(draft.copy(style = next))
    }

    fun undo() {
        if (!canAdjust) return
        val previous = history.lastOrNull() ?: return
        val current = draft
        fun apply() {
            if (draft != current || history.lastOrNull() != previous) return
            history.removeAt(history.lastIndex)
            if (previous.style.picture != draft.style.picture) replacement = null
            draft = previous
            failed = false
        }
        if (previous.anchors != current.anchors && restorePlacement?.invoke(previous, ::apply) == true) return
        if (previous.sites != current.sites && tileSlots?.rearrange(current.tiles(), previous.tiles(), ::apply) == true) return
        apply()
    }
}

internal class HomeEditCommands(
    val session: HomeEditSession, val close: () -> Unit, val save: () -> Unit,
)

@Composable
internal fun rememberHomeEditCommands(
    session: HomeEditSession, store: HomeImages, onSaved: (HomeLayout) -> Unit, close: () -> Unit,
): HomeEditCommands {
    val scope = rememberCoroutineScope()
    // The launcher gesture captures the pointer before the first layout.
    // Wait for that handoff and release before composing invisible commands.
    if (!session.toolsReady) LaunchedEffect(session) {
        withFrameNanos { }
        snapshotFlow { session.moving }.first { !it }
        session.toolsReady = true
    }
    val saved by rememberUpdatedState(onSaved)
    val dismissed by rememberUpdatedState(close)
    return remember(session, store) {
        HomeEditCommands(session, { if (session.canAdjust) dismissed() }) save@{
            if (!session.canAdjust) return@save
            val draft = session.draft
            session.busy = true
            val bitmap = session.replacement
            val keys = draft.pictureKeys
            val pictures = session.pictures.filterKeys { it in keys }
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { store.write(draft, bitmap, pictures) }
                    saved(draft)
                } catch (_: IOException) {
                    session.failed = true
                } finally {
                    session.busy = false
                }
            }
        }
    }
}

/** The editor's sheets must be siblings of the browser column. A full-screen sheet
 * inside the bottom toolbar consumes the toolbar's height and collapses the webpage. */
@Composable
internal fun HomeEditorOverlay(session: HomeEditSession, kind: ToolbarKind) {
    when (session.sheet) {
        HomeSheet.SITES -> EditHomeSites(session)
        HomeSheet.BLOCKS -> EditHomeOptions(session, kind, components = true)
        HomeSheet.STYLE -> EditHomeOptions(session, kind, components = false)
        null -> Unit
    }
    // Editing an item keeps the underlying sheet, folder and scroll position alive.
    session.editing?.let { current ->
        val site = session.draft.sites.getOrNull(current)
        SiteEditor(session.draft, current.takeIf { it >= 0 }, session::editSite,
            { session.editing = null }, site?.pictureKey?.let { session.pictures[it] }, session.folder)
    }
}

@Composable
internal fun HomeToolGroup(content: @Composable ColumnScope.() -> Unit) {
    if (LocalMiuix.current) MiuixPreferenceGroup(null, content = content)
    else Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), content = content)
    }
}

@Composable
private fun EditHomeOptions(session: HomeEditSession, kind: ToolbarKind, components: Boolean) {
    val draft = session.draft
    val enabled = session.canAdjust && session.editing == null
    val title = if (components) "主页组件" else "壁纸与时钟"
    val pictures = androidx.compose.ui.platform.LocalContext.current.applicationContext as? BingPictureSource
    fun dismiss() { if (enabled) session.show(null) }
    AdaptivePanel(title, ::dismiss, gestures = enabled) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 16.dp)) {
            HomeToolHeader(title, ::dismiss, enabled)
            if (components) Column(Modifier.browserVerticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HomeToolGroup {
                    draft.order.forEach { block ->
                        val visible = block !in draft.hidden
                        if (block == HomeBlock.SITES && draft.sites.isEmpty()) {
                            SettingLink("快捷网站", "添加网站", R.drawable.ic_page, enabled) { session.editing = -1 }
                        } else SettingsToggle(block.label, null, visible, enabled) {
                            if (it != visible) session.update(draft.toggle(block))
                        }
                    }
                }
                if (kind in draft.anchors) {
                    BrowserButton(style = ActionStyle.Tonal, onClick = { session.resetPlacement(kind) }, enabled = enabled,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("恢复默认位置") }
                }
            } else StylePanel(draft.style, pictures, session.busy, { session.busy = it },
                { session.applyStyle(it, session.replacement) }, session::applyStyle, session.failed, session::startFraming)
        }
    }
}
