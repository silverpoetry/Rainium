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

/** Resolve only selected IDs against their own provider. Do not use cached
 * list rows, cross-provider deduplication, or a filename to authorize actions. */
internal fun TransferSelection.verifiedKeys(
    system: (List<Long>) -> List<Transfer>,
    published: (List<Long>) -> List<Transfer>,
    previous: () -> List<Transfer>,
): Set<TransferKey> {
    val verified = mutableSetOf<TransferKey>()
    fun verify(batch: List<Transfer>, read: () -> List<Transfer>) {
        val fresh = try {
            read().associateBy { it.key }
        } catch (cancelled: java.util.concurrent.CancellationException) {
            throw cancelled
        } catch (_: RuntimeException) {
            return
        }
        for (item in batch) {
            val actual = fresh[item.key] ?: continue
            if (item.matchesForRemoval(actual)) verified += item.key
        }
    }
    // Bound provider query arguments, including on devices with a low SQL limit.
    for (batch in items.filter { it.key is TransferKey.SystemJob }.chunked(128)) {
        verify(batch) { system(batch.map { (it.key as TransferKey.SystemJob).id }) }
    }
    for (batch in items.filter { it.key is TransferKey.Published }.chunked(128)) {
        verify(batch) { published(batch.map { (it.key as TransferKey.Published).id }) }
    }
    val legacy = items.filter { it.key is TransferKey.Previous }
    if (legacy.isNotEmpty()) verify(legacy, previous)
    return verified
}
