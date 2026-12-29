package silverpoetry.rainium.browser

enum class HomeBlock { CLOCK, SEARCH, SITES }

data class HomeSite @JvmOverloads constructor(
    val name: String,
    val url: String,
    val folder: String = "",
    val icon: ShortcutIcon = ShortcutIcon.Automatic,
) {
    init {
        require(folder == folder.trim() && folder.length <= 24 && folder.none { it.isISOControl() })
        require(name.isNotBlank() && name.length <= 40 && name.none { it.isISOControl() })
        require(url.length <= 4096 && NavigationPolicy.WEB.accepts(url))
    }

    val pictureKey: String? get() = (icon as? ShortcutIcon.Picture)?.key
    val host: String get() = checkNotNull(NavigationPolicy.WEB.resolve(url)).host

    companion object {
        fun shortcut(title: String, url: String): HomeSite? {
            val label = title.filterNot(Char::isISOControl).trim().take(40).trimEnd { it.isHighSurrogate() }
            if (!NavigationPolicy.WEB.accepts(url)) return null
            return parse(label.ifBlank { checkNotNull(NavigationPolicy.WEB.resolve(url)).host.take(40) }, url)
        }

        fun parse(name: String, input: String): HomeSite? {
            val value = input.trim()
            val url = if ("://" in value) value else "https://$value"
            val destination = NavigationPolicy.WEB.resolve(url) ?: return null
            val label = name.trim().ifEmpty { destination.host }
            return try { HomeSite(label, destination.value) } catch (_: IllegalArgumentException) { null }
        }
    }
}

data class HomeLayout(
    val order: List<HomeBlock> = HomeBlock.entries,
    val hidden: Set<HomeBlock> = emptySet(),
    val sites: List<HomeSite> = emptyList(),
    val style: HomeStyle = HomeStyle(),
    val anchors: Map<ToolbarKind, Map<HomeBlock, Int>> = emptyMap(),
) {
    init {
        require(order.size == HomeBlock.entries.size && order.containsAll(HomeBlock.entries))
        require(anchors.values.all { it.isNotEmpty() && it.values.all { y -> y in 0..1000 } })
        require(sites.size <= MAX_SITES && sites.distinctBy { it.url }.size == sites.size)
    }

    fun visible(privateMode: Boolean, showPrivateSites: Boolean = false) = order.filterNot {
        it in hidden || it == HomeBlock.SITES && (sites.isEmpty() || privateMode && !showPrivateSites)
    }

    fun toggle(block: HomeBlock) = copy(hidden = if (block in hidden) hidden - block else hidden + block)
    fun place(kind: ToolbarKind, block: HomeBlock, center: Int) =
        copy(anchors = anchors + (kind to (anchors[kind].orEmpty() + (block to center.coerceIn(0, 1000)))))

    fun resetPlacement(kind: ToolbarKind) = copy(anchors = anchors - kind)
    fun moveBlock(index: Int, delta: Int) = copy(order = order.moved(index, delta))
    /** Folders occupy the position of their first member. Ungrouped URLs are individual tiles. */
    fun tiles(): List<List<HomeSite>> = sites.groupBy { it.folder to if (it.folder.isEmpty()) it.url else "" }.values.toList()

    fun moveTile(from: Int, to: Int): HomeLayout {
        if (from == to) return this
        return copy(sites = tiles().moved(from, to - from).flatten())
    }

    /** A folder can have non-contiguous entries in older backups. Change only
     * those entries so neither the folder nor an unrelated shortcut jumps. */
    fun moveInFolder(folder: String, from: Int, to: Int): HomeLayout {
        if (folder.isEmpty() || from == to) return this
        val positions = sites.indices.filter { sites[it].folder == folder }
        if (from !in positions.indices || to !in positions.indices) return this
        val members = positions.map { sites[it] }.moved(from, to - from)
        val edited = sites.toMutableList()
        positions.forEachIndexed { index, slot -> edited[slot] = members[index] }
        return copy(sites = edited)
    }

    fun moveSite(index: Int, delta: Int) = copy(sites = sites.moved(index, delta))
    fun removeSite(index: Int) = copy(sites = sites.toMutableList().apply { removeAt(index) })

    fun pin(site: HomeSite): HomeLayout? =
        if (sites.any { it.url == site.url }) copy(hidden = hidden - HomeBlock.SITES) else putSite(null, site)

    fun putSite(index: Int?, site: HomeSite): HomeLayout? {
        if (sites.withIndex().any { it.index != index && it.value.url == site.url }) return null
        if (index == null && sites.size >= MAX_SITES) return null
        val updated = sites.toMutableList()
        if (index == null) updated.add(site) else updated[index] = site
        return copy(sites = updated, hidden = if (index == null) hidden - HomeBlock.SITES else hidden)
    }

    private fun <T> List<T>.moved(index: Int, delta: Int): List<T> {
        require(index in indices && index + delta in indices)
        return toMutableList().apply { add(index + delta, removeAt(index)) }
    }

    companion object { const val MAX_SITES = 12 }
}

data class PinResult(val layout: HomeLayout, val status: Status) {
    enum class Status { ADDED, EXISTING, FULL }
}

interface HomeStore {
    fun read(): HomeLayout
    fun pin(site: HomeSite): PinResult
    fun write(layout: HomeLayout)
}
