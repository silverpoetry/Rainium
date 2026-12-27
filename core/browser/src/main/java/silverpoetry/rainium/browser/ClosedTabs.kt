package silverpoetry.rainium.browser

/** A stable handle prevents a delayed Undo from reopening a different group. */
data class ClosedGroup(val key: Long, val title: String, val size: Int)
data class TabClosure(val count: Int, val undo: ClosedGroup? = null)

/** In-memory, regular documents only. Never record private, blank or externally closed pages. */
internal class ClosedTabs<T : WindowPage> {
    private data class Item(
        val id: TabId, val position: Int, val links: TabLinks, val pinned: Boolean, val tab: WindowSession.Tab,
    )
    private data class Group(
        val summary: ClosedGroup, val time: Long, val entries: List<Item>, val selected: Int,
        var placeholder: TabId? = null,
    ) {
        val bytes get() = entries.sumOf { it.tab.state.size }
    }

    private var sequence = 0L
    private val groups = ArrayDeque<Group>()
    val summaries get() = groups.map { it.summary }

    fun capture(tabs: TabStore<T>, ids: Set<TabId>): ClosedGroup? {
        val pages = ArrayList<Item>()
        var remaining = WindowSession.MAX_HISTORY
        val order = tabs.tabs(BrowsingMode.REGULAR)
        for ((position, info) in order.withIndex()) {
            if (info.id !in ids) continue
            val tab = tabs.page(info.id)?.snapshot()?.takeIf { it.state.isNotEmpty() } ?: continue
            // Never promise a batch undo that would silently drop a page for lack of space.
            remaining -= tab.state.size
            if (remaining < 0 || pages.size >= WindowSession.MAX_TABS) return null
            pages.add(Item(info.id, position, tabs.regularLinks(info.id), tabs.isPinned(info.id), tab))
        }
        if (pages.isEmpty()) return null
        val selected = pages.indexOfFirst { it.id == tabs.selected?.id }.coerceAtLeast(0)
        val summary = ClosedGroup(++sequence, pages[selected].tab.title, pages.size)
        groups.addFirst(Group(summary, System.currentTimeMillis(), pages, selected))
        while (groups.size > 8 || groups.sumOf { it.bytes } > WindowSession.MAX_HISTORY) groups.removeLast()
        return summary
    }

    fun setPlaceholder(summary: ClosedGroup, id: TabId) {
        groups.firstOrNull { it.summary == summary }?.placeholder = id
    }

    fun restore(key: Long, tabs: TabStore<T>, create: (WindowSession.Tab) -> T): Boolean {
        val group = groups.firstOrNull { it.summary.key == key } ?: return false
        val spare = group.placeholder?.takeIf {
            tabs.selected?.id == it && !tabs.isPinned(it) && tabs.current?.history?.position == HomeHistory.Position.EMPTY
        }
        val restored = group.entries.map { page ->
            tabs.restoreLinked(create(page.tab), page.position, page.pinned, page.links)
        }
        groups.remove(group)
        tabs.select(restored[group.selected])
        if (spare != null) tabs.remove(spare)
        return true
    }

    fun rewrite(edit: (WindowSession.Tab) -> WindowSession.Tab) {
        for (index in groups.indices) {
            val group = groups[index]
            groups[index] = group.copy(entries = group.entries.map { it.copy(tab = edit(it.tab)) })
        }
    }

    fun forget(since: Long = 0) {
        require(since >= 0)
        groups.removeAll { it.time >= since }
    }
}
