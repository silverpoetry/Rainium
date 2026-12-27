package silverpoetry.rainium.downloads

/** Snapshot the user's selection. A confirmation may outlive progress, completion or a provider rescan. */
class TransferSelection(input: List<Transfer>) {
    val items = input.distinctBy { it.key }
    val previous = items.count { it.key is TransferKey.Previous }
    val complete = items.count { it.state == TransferState.COMPLETE && it.key !is TransferKey.Previous }
    val active = items.count { it.active }
    val interrupted = items.count { !it.active && it.state != TransferState.COMPLETE && it.key is TransferKey.Browser }

    init { require(input.isNotEmpty() && items.size == input.size) }
}

/** Progress may advance, but a cancel operation must never turn into file deletion. */
internal fun Transfer.matchesForRemoval(current: Transfer): Boolean {
    if (key != current.key || name != current.name || active != current.active) return false
    if (active) return true
    return state == current.state && length == current.length && modifiedMillis == current.modifiedMillis
}
