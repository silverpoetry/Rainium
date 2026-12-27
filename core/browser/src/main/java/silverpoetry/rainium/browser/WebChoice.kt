package silverpoetry.rainium.browser

/** One document-owned request. Group headings keep their source indices. */
class WebChoice(
    val rows: List<Row>,
    val multiple: Boolean,
    private var reply: java.util.function.Consumer<IntArray?>?,
) {
    var actionTitle: String? = null
        private set

    fun asActions(title: String) = apply {
        require(!multiple && title.isNotBlank())
        actionTitle = title
    }

    data class Row(val label: String, val heading: Boolean, val enabled: Boolean, val selected: Boolean)

    val initial = rows.indices.filter { rows[it].selected && !rows[it].heading }.toSet()

    fun confirm(indices: Set<Int>): Boolean {
        if (reply == null || indices.any { it !in rows.indices }) return false
        if (!multiple && (indices.size != 1 || !rows[indices.first()].enabled)) return false
        if (indices.any { rows[it].heading }) return false
        if (multiple && rows.indices.any { !rows[it].enabled && ((it in initial) != (it in indices)) }) return false
        complete(indices.sorted().toIntArray())
        return true
    }

    fun cancel() = complete(null)
    fun invalidate() { reply = null }

    private fun complete(value: IntArray?) {
        val task = reply ?: return
        invalidate()
        task.accept(value)
    }
}
