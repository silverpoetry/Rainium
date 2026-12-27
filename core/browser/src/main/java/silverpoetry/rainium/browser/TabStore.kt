package silverpoetry.rainium.browser

import java.util.UUID

enum class BrowsingMode { REGULAR, PRIVATE }

data class TabId(val value: UUID = UUID.randomUUID())
data class TabInfo(val id: TabId, val mode: BrowsingMode)

/** A callback is only valid for the active selection and the navigation that started it. */
data class PageTicket internal constructor(val tab: TabId, internal val revision: Long)

/**
 * Retained by an undo entry, never by the native engine. Children hold only the direct
 * opener's anchor. An anchor has no page reference or parent chain, and is disconnected
 * on close. Undo binds it to a fresh id so old callbacks cannot address a restored tab.
 */
internal class TabLinks(val opener: Anchor? = null) {
    class Anchor {
        var current: TabId? = null
            private set
        fun attach(id: TabId) {
            check(current == null)
            current = id
        }
        fun detach() { current = null }
    }

    val self = Anchor()
}

/** UI-thread owner of one window's tabs. Engine references stay in the adapter that instantiates T. */
class TabStore<T : AutoCloseable>(
    private val create: (BrowsingMode) -> T,
    private val visibility: (T, Boolean) -> Unit,
) : AutoCloseable {
    private class Entry<T>(val info: TabInfo, val page: T, val links: TabLinks, var lastSelectionRevision: Long = 0, var pinned: Boolean = false)

    private val entries = linkedMapOf<TabId, Entry<T>>()
    private var revision = 0L
    private var closed = false
    var selected: TabInfo? = null
        private set
    val current get() = selected?.let { entries.getValue(it.id).page }
    val size get() = entries.size

    // Structural snapshots contain no pages or addresses. Publish fresh read-only
    // collections only after a structural change, before calling into any observer.
    private class Index(
        val regular: List<TabInfo>, val privateTabs: List<TabInfo>, val pinned: Set<TabId>,
    ) {
        val all = when {
            privateTabs.isEmpty() -> regular
            regular.isEmpty() -> privateTabs
            else -> buildList(regular.size + privateTabs.size) {
                addAll(regular)
                addAll(privateTabs)
            }
        }
    }

    private var cachedIndex: Index? = null
    private fun structure(): Index {
        cachedIndex?.let { return it }
        val regular = ArrayList<TabInfo>()
        val privateTabs = ArrayList<TabInfo>()
        val pinned = linkedSetOf<TabId>()
        for (entry in entries.values) {
            if (entry.info.mode == BrowsingMode.REGULAR) regular.add(entry.info)
            else privateTabs.add(entry.info)
            if (entry.pinned) pinned.add(entry.info.id)
        }
        return Index(java.util.Collections.unmodifiableList(regular),
            java.util.Collections.unmodifiableList(privateTabs),
            java.util.Collections.unmodifiableSet(pinned)).also { cachedIndex = it }
    }

    fun tabs(mode: BrowsingMode): List<TabInfo> = when (mode) {
        BrowsingMode.REGULAR -> structure().regular
        BrowsingMode.PRIVATE -> structure().privateTabs
    }
    internal fun allTabs(): List<TabInfo> = structure().all

    fun regularMatches(id: TabId, matches: (T) -> Boolean): Boolean {
        val entry = entries[id] ?: return false
        return entry.info.mode == BrowsingMode.REGULAR && matches(entry.page)
    }
    fun <R> snapshot(read: (T) -> R): Map<TabId, R> = entries.mapValues { read(it.value.page) }

    fun open(mode: BrowsingMode): TabId = insert(mode, create, true)

    fun restoreRegular(page: T, position: Int = -1, pinned: Boolean = false, opener: TabId? = null): TabId {
        val parent = opener?.let(entries::get)?.takeIf { it.info.mode == BrowsingMode.REGULAR }
        return restoreLinked(page, position, pinned, TabLinks(parent?.links?.self))
    }

    internal fun regularLinks(id: TabId): TabLinks =
        entries.getValue(id).also { check(it.info.mode == BrowsingMode.REGULAR) }.links

    internal fun restoreLinked(page: T, position: Int, pinned: Boolean, links: TabLinks): TabId {
        val id = insert(BrowsingMode.REGULAR, { page }, false, links)
        if (pinned || position >= 0) place(id, position, pinned)
        return id
    }

    internal val pinnedIds get() = structure().pinned
    internal fun isPinned(id: TabId) = entries[id]?.pinned == true
    internal fun page(id: TabId): T? = entries[id]?.page
    internal fun identify(page: T) = entries.values.firstOrNull { it.page === page }?.info

    /** A pinned prefix is part of tab order. Neither changing it nor moving a tab activates a page. */
    internal fun place(id: TabId, position: Int, pin: Boolean = isPinned(id)): Boolean {
        val item = entries[id] ?: return false
        if (item.info.mode != BrowsingMode.REGULAR) return false
        val order = entries.values.filter { it.info.mode == BrowsingMode.REGULAR }.toMutableList()
        val previous = order.indexOf(item)
        order.removeAt(previous)
        val count = order.count { it.pinned }
        val index = when {
            position == -1 -> if (pin || item.pinned) count else order.size
            pin -> position.coerceIn(0, count)
            else -> position.coerceIn(count, order.size)
        }
        if (item.pinned == pin && previous == index) return true
        cachedIndex = null
        item.pinned = pin
        order.add(index, item)
        for (entry in order) {
            entries.remove(entry.info.id)
            entries[entry.info.id] = entry
        }
        return true
    }

    fun openChild(source: T, page: T, background: Boolean): TabId? {
        val parent = selected ?: return null
        if (source !== current || entries.values.any { it.page === page }) return null
        return insert(parent.mode, { page }, !background, TabLinks(entries.getValue(parent.id).links.self))
    }

    fun liveOpener(id: TabId): TabId? = entries[id]?.links?.opener?.current

    /** Keep linked windows alive together. Selection recency never changes display order. */
    internal fun idleRegularPages(keepPinned: Boolean = false): List<T> {
        val parents = entries.values.mapNotNullTo(mutableSetOf()) { it.links.opener?.current }
        return entries.values.filter {
            it.info.mode == BrowsingMode.REGULAR && it.info != selected && (!keepPinned || !it.pinned) &&
                it.links.opener?.current == null && it.info.id !in parents
        }.sortedBy { it.lastSelectionRevision }.map { it.page }
    }

    fun closeChild(page: T): Boolean {
        val child = entries.values.firstOrNull { it.page === page } ?: return false
        return child.links.opener != null && remove(child.info.id)
    }

    private fun insert(mode: BrowsingMode, factory: (BrowsingMode) -> T, activate: Boolean, links: TabLinks = TabLinks()): TabId {
        check(!closed)
        val info = TabInfo(TabId(), mode)
        val page = factory(mode)
        links.self.attach(info.id)
        entries[info.id] = Entry(info, page, links)
        cachedIndex = null
        if (activate) select(info.id)
        return info.id
    }

    fun select(id: TabId): Boolean {
        val next = entries[id] ?: return false
        if (selected == next.info) return true
        val old = current
        revision++
        selected = next.info
        next.lastSelectionRevision = revision
        old?.let { visibility(it, false) }
        visibility(next.page, true)
        return true
    }

    fun beginNavigation(): PageTicket = PageTicket(checkNotNull(selected).id, ++revision)

    fun accepts(ticket: PageTicket) = selected?.id == ticket.tab && revision == ticket.revision

    fun remove(id: TabId): Boolean = remove(setOf(id))

    /** Pick the one surviving target before releasing anything. Never wake intermediate tabs. */
    internal fun remove(ids: Set<TabId>): Boolean {
        if (closed || ids.isEmpty() || !entries.keys.containsAll(ids)) return false
        val active = selected
        if (active != null && active.id in ids) {
            val same = tabs(active.mode)
            val index = same.indexOf(active)
            val next = liveOpener(active.id)?.takeUnless(ids::contains)
                ?: same.asSequence().drop(index + 1).firstOrNull { it.id !in ids }?.id
                ?: same.take(index).lastOrNull { it.id !in ids }?.id
            if (next != null) select(next) else {
                revision++
                val old = checkNotNull(current)
                selected = null
                visibility(old, false)
            }
        }
        val removed = ids.map { id ->
            val entry = entries.remove(id)!!
            entry.links.self.detach()
            entry.page
        }
        cachedIndex = null
        removed.forEach { it.close() }
        return true
    }

    override fun close() {
        if (closed) return
        closed = true
        revision++
        val visible = current
        selected = null
        val pending = entries.values.toList().asReversed()
        entries.clear()
        cachedIndex = null
        pending.forEach { it.links.self.detach() }
        visible?.let { visibility(it, false) }
        pending.forEach { it.page.close() }
    }
}
