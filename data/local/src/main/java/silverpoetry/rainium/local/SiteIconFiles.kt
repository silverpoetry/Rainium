package silverpoetry.rainium.local

import silverpoetry.rainium.browser.HomeSite
import silverpoetry.rainium.browser.IconOrigin
import silverpoetry.rainium.browser.ShortcutIcon
import java.io.File
import java.security.MessageDigest
import java.util.Base64

internal fun automaticSites(sites: List<HomeSite>): Map<IconOrigin, String> = buildMap {
    for (site in sites) {
        if (site.icon != ShortcutIcon.Automatic) continue
        val origin = IconOrigin.from(site.url) ?: continue
        putIfAbsent(origin, site.url)
    }
}

/** Serialized with loads, live updates and clears. Only the cache has a browsing lifetime. */
internal class SiteIconFiles<T : Any>(
    private val cache: File,
    private val home: File,
    private val decode: (File) -> T?,
    private val encode: (File, T) -> Unit,
) {
    // Preserve the existing cache keys. No paths, site names or URLs on disk.
    private fun name(origin: IconOrigin): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(origin.value.toByteArray())
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest) + ".png"
    }

    fun retain(origins: Set<IconOrigin>) {
        val keep = origins.mapTo(mutableSetOf(), ::name)
        home.listFiles()?.forEach { file ->
            if (file.name !in keep) file.delete()
        }
    }

    fun load(origin: IconOrigin, pinned: Boolean): T? {
        val key = name(origin)
        if (pinned) decode(File(home, key))?.let { return it }
        // Upgrade or newly pinned site. Promote a validated image before a queued clear runs.
        val icon = decode(File(cache, key)) ?: return null
        if (pinned) encode(File(home, key), icon)
        return icon
    }

    fun save(origin: IconOrigin, image: T, pinned: Boolean) {
        val key = name(origin)
        if (pinned) encode(File(home, key), image)
        else {
            encode(File(cache, key), image)
            val entries = temporary()
            if (entries.size > 256) entries.sortedBy { it.lastModified() }.take(entries.size - 256).forEach { it.delete() }
        }
    }

    fun clear() { temporary().forEach { it.delete() } }

    private fun temporary() = cache.listFiles { file -> file.extension == "png" }.orEmpty()
}
