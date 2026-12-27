package silverpoetry.rainium.browser

/** Match only the current group, without exposing paths, query strings or fragments. */
fun WindowState.matchingTabs(text: String): List<TabInfo> {
    val active = selected ?: return emptyList()
    val key = text.trim().removePrefix("https://").trimEnd('/')
    if (key.isEmpty() || key.length > 256) return emptyList()
    return tabs.asSequence()
        .filter { it.mode == active.mode && (it.id != active.id || home) }
        .filter { origins[it.id]?.label.orEmpty().contains(key, true) || titles[it.id].orEmpty().contains(key, true) }
        .sortedBy { !origins[it.id]?.label.orEmpty().startsWith(key, true) }
        .take(5).toList()
}


fun WindowState.matchesOpenPage(matches: List<TabInfo>, url: String, sameDocument: (TabId, String) -> Boolean): Boolean {
    if (selected?.mode != BrowsingMode.REGULAR || matches.isEmpty()) return false
    val origin = IconOrigin.from(url) ?: return false
    return matches.any { it.mode == BrowsingMode.REGULAR && origins[it.id] == origin && sameDocument(it.id, url) }
}
