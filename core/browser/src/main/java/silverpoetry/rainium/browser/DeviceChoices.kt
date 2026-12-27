package silverpoetry.rainium.browser

/** A prompt owns this short-lived UI-thread list. Never select by position:
 * identical names and device reconnects must not inherit another grant. */
class DeviceChoices {
    data class Item(val id: String, val label: String)
    data class State(val items: List<Item>, val selected: String?, val scanning: Boolean)

    private val entries = linkedMapOf<String, Item>()
    private var selected: String? = null
    private var scanning = true
    private var observer: ((State) -> Unit)? = null
    private var closed = false
    val state get() = State(entries.values.toList(), selected, scanning)

    fun observe(listener: ((State) -> Unit)?) {
        if (closed) return
        observer = listener
        notifyOwner()
    }
    private fun notifyOwner() { observer?.invoke(state) }

    fun add(id: String?, name: String?) {
        if (closed || id.isNullOrBlank() || id.length > 512) return
        val label = name.orEmpty().take(200).filterNot {
            it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069'
        }.trim().ifBlank { "USB 设备" }
        val next = Item(id, label)
        if (entries.put(id, next) == next) return
        if (selected == id) selected = null
        notifyOwner()
    }

    fun remove(id: String?) {
        if (closed || entries.remove(id) == null) return
        if (selected == id) selected = null
        notifyOwner()
    }

    fun ready() {
        if (!scanning || closed) return
        scanning = false
        notifyOwner()
    }

    fun select(id: String) {
        if (closed || id !in entries || selected == id) return
        selected = id
        notifyOwner()
    }

    internal fun result(): String? = selected?.takeIf { !closed && it in entries }

    internal fun close() {
        closed = true
        observer = null
        entries.clear()
        selected = null
    }
}
