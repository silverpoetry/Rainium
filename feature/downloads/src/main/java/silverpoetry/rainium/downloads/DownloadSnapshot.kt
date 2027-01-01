package silverpoetry.rainium.downloads

data class DownloadSnapshot(val rows: List<Transfer>, val unavailable: List<String>)

/** One presentation per file while MediaStore publication and the last progress
 * event are in flight. Filename heuristics never grant file access or deletion. */
fun mergeDownloads(tasks: List<Transfer>, saved: List<Transfer>): List<Transfer> {
    if (tasks.isEmpty()) return saved
    if (saved.isEmpty()) return tasks
    val known = tasks.mapNotNullTo(hashSetOf()) { it.mediaId }
    val finishing = tasks.filter { it.finalizing && it.mediaId == null }
    if (known.isEmpty() && finishing.isEmpty()) return tasks + saved
    val files = saved.filterNot { (it.key as? TransferKey.Published)?.id in known }
    if (finishing.isEmpty()) return tasks + files
    val hidden = mutableSetOf<TransferKey>()
    for (task in finishing) {
        val matching = files.singleOrNull { file ->
            file.key is TransferKey.Published && file.name == task.name && file.length == task.done &&
                file.modifiedMillis >= task.modifiedMillis - 999L
        }
        if (matching != null) hidden.add(matching.key)
    }
    return tasks + files.filterNot { it.key in hidden }
}
