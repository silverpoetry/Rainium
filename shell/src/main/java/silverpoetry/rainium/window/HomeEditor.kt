package silverpoetry.rainium.window

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import silverpoetry.rainium.design.browserVerticalScroll
import silverpoetry.rainium.design.ReorderSlots
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import java.io.IOException

internal enum class HomeSheet { BLOCKS, SITES, WALLPAPER, BING, CLOCK }

internal class HomeEditSession(initial: HomeLayout) {
    // A pending touch may outlive the first drawing pass, never an editor.
    val pickupKey = Any()
    var toolsReady by mutableStateOf(true)
    var draft by mutableStateOf(initial)
        private set
    var editingPrivate by mutableStateOf(false)
    // Keep the selected day while framing. Drop thumbnails on leaving the gallery.
    var bing by mutableStateOf<BingSelection?>(null)
        private set
    val framingPrivate get() = framing != null && editingPrivate
    var wallpapers by mutableStateOf<Map<String, Bitmap>>(emptyMap())
        private set
    var framing by mutableStateOf<WallpaperStyle?>(null)
    var framingImage by mutableStateOf<Bitmap?>(null)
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
        bing = if (sheet == HomeSheet.BING) bing ?: BingSelection() else null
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

    fun image(style: WallpaperStyle): Bitmap? =
        if (style == framing && framingImage != null) framingImage else style.picture?.let(wallpapers::get)

    fun startFraming(style: WallpaperStyle, image: Bitmap? = null) {
        sheet = null
        folder = null
        framingImage = image
        framing = style
    }

    fun finishFraming(accept: Boolean) {
        val style = framing ?: return
        if (accept) applyWallpaper(style, framingImage)
        framing = null
        framingImage = null
        show(if (!accept && bing != null) HomeSheet.BING else HomeSheet.WALLPAPER)
    }

    fun inspect(block: HomeBlock) {
        show(when (block) {
            HomeBlock.CLOCK -> HomeSheet.CLOCK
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

    fun applyWallpaper(next: WallpaperStyle, bitmap: Bitmap? = null) {
        val style = draft.style.withWallpaper(editingPrivate, next)
        // Retain at most one full-sized import per mode. Never discard an
        // unsaved picture for the other mode, including on cancel or undo.
        val displaced = wallpapers.keys - style.wallpaperKeys
        if (bitmap != null) wallpapers = wallpapers + (requireNotNull(next.picture) to bitmap)
        update(draft.copy(style = style))
        if (displaced.isNotEmpty()) {
            history.removeAll { old -> old.style.wallpaperKeys.any { it in displaced } }
            wallpapers = wallpapers - displaced
        }
    }

    fun undo() {
        if (!canAdjust) return
        val previous = history.lastOrNull() ?: return
        val current = draft
        fun apply() {
            if (draft != current || history.lastOrNull() != previous) return
            history.removeAt(history.lastIndex)
            wallpapers = wallpapers.filterKeys { it in previous.style.wallpaperKeys }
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
            val wallpapers = session.wallpapers
            val keys = draft.pictureKeys
            val pictures = session.pictures.filterKeys { it in keys }
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { store.write(draft, wallpapers, pictures) }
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
internal fun HomeEditorOverlay(session: HomeEditSession, kind: ToolbarKind, store: HomeImages) {
    when (session.sheet) {
        HomeSheet.SITES -> EditHomeSites(session)
        HomeSheet.BLOCKS, HomeSheet.CLOCK, HomeSheet.WALLPAPER, HomeSheet.BING -> HomeOptions(session, kind, store)
        null -> Unit
    }
    // Editing an item keeps the underlying sheet, folder and scroll position alive.
    session.editing?.let { current ->
        val site = session.draft.sites.getOrNull(current)
        SiteEditor(session.draft, current.takeIf { it >= 0 }, session::editSite,
            { session.editing = null }, site?.pictureKey?.let { session.pictures[it] }, session.folder)
    }
}

private val HomeSheet.title get() = when (this) {
    HomeSheet.BLOCKS -> "主页组件"
    HomeSheet.CLOCK -> "时钟"
    HomeSheet.WALLPAPER -> "壁纸"
    HomeSheet.BING -> "必应壁纸"
    HomeSheet.SITES -> "快捷网站"
}

@Composable
private fun HomeOptions(session: HomeEditSession, kind: ToolbarKind, store: HomeImages) {
    val page = session.sheet ?: return
    val enabled = session.canAdjust && session.editing == null
    val pictures = page == HomeSheet.WALLPAPER || page == HomeSheet.BING
    fun dismiss() { if (enabled) session.show(null) }
    fun back() { if (enabled) session.show(HomeSheet.WALLPAPER) }
    AdaptivePanel(page.title, ::dismiss, gestures = enabled, wideWidth = if (pictures) 552.dp else 412.dp) {
        // A glass sheet renders in its own composition. Resolve the header, Back
        // and the content together here, without capturing the previous destination.
        val current = session.sheet ?: return@AdaptivePanel
        val inGallery = current == HomeSheet.BING
        BackHandler(enabled = inGallery) { back() }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            EditorHeader(current.title, enabled, if (inGallery) ::back else null, LocalPanelClose.current ?: ::dismiss)
            key(current) {
                Column(Modifier.fillMaxWidth().browserVerticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    when (current) {
                        HomeSheet.CLOCK -> ClockPanel(session)
                        HomeSheet.BLOCKS -> EditHomeBlocks(session, kind)
                        HomeSheet.WALLPAPER -> WallpaperPanel(session, store)
                        HomeSheet.BING -> session.bing?.let { BingPanel(session, it) }
                        HomeSheet.SITES -> Unit
                    }
                }
            }
        }
    }
}
