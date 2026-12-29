package silverpoetry.rainium.window

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import silverpoetry.rainium.browser.BookmarkOrder
import silverpoetry.rainium.browser.Bookmarks

/** One visit to the library. Return destinations hold presentation state only.
 * Never put the records, selection, popups or pending destructive actions here. */
@Stable
internal class LibrarySession(val owner: silverpoetry.rainium.browser.TabInfo? = null) {
    // Both panes can stay mounted within a library visit. Ordinary startup needs neither list.
    val books by lazy(LazyThreadSafetyMode.NONE) { BookPane() }
    val visits by lazy(LazyThreadSafetyMode.NONE) { HistoryPane() }
}

/** Only explicit bar selections anticipate the pager. Ordinary swipes still commit at rest. */
@Stable
internal class LibraryIndicator {
    class Request(val history: Boolean)
    private var pending by mutableStateOf<Request?>(null)

    fun selected(landed: Boolean) = pending?.history ?: landed

    fun request(landed: Boolean, history: Boolean): Request? =
        if (selected(landed) == history) null else Request(history).also { pending = it }

    fun finish(request: Request) {
        // A superseded scroll also runs its finally block, even on a quick A → B → A.
        if (pending === request) pending = null
    }
}

@Stable
internal open class LibraryPane {
    val position = LazyListState()
    var query by mutableStateOf("")
        private set
    var limit by mutableIntStateOf(Bookmarks.PAGE_SIZE)
        private set

    fun search(text: String) {
        if (text == query) return
        query = text
        restart()
    }

    fun more() { limit += Bookmarks.PAGE_SIZE }

    protected fun restart() {
        limit = Bookmarks.PAGE_SIZE
        position.requestScrollToItem(0)
    }
}

@Stable
internal class BookPane : LibraryPane() {
    val folderPosition = LazyListState()
    var folder by mutableStateOf<String?>(null)
        private set
    var order by mutableStateOf(BookmarkOrder.RECENT)
        private set

    fun filter(name: String?) {
        if (folder == name) return
        folder = name
        restart()
    }

    fun sort(next: BookmarkOrder) {
        if (order == next) return
        order = next
        restart()
    }
}

@Stable
internal class HistoryPane : LibraryPane() {
    var bySite by mutableStateOf(false)
        private set

    fun regroup() {
        bySite = !bySite
        position.requestScrollToItem(0)
    }
}

private val rowSlide = tween<IntOffset>(172, easing = FastOutSlowInEasing)

internal fun Modifier.libraryMotion(scope: LazyItemScope): Modifier = with(scope) {
    // Reorder existing rows without allocating fade layers for entering/leaving items.
    this@libraryMotion.animateItem(fadeInSpec = null, placementSpec = rowSlide, fadeOutSpec = null)
}
