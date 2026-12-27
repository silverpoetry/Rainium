package silverpoetry.rainium.browser

/** A range may append only when the server returned exactly the requested suffix.
 * A complete response to a range request always replaces the private partial file.
 * In both cases the completed package must subsequently pass signature and id validation.
 */
class PackageResponse private constructor(val offset: Long, val total: Long) {
    companion object {
        private val range = Regex("bytes ([0-9]{1,10})-([0-9]{1,10})/([0-9]{1,10})")
        fun accept(code: Int, existing: Long, length: Long, contentRange: String?): PackageResponse? {
            val limit = Crx3Package.MAX_FILE.toLong()
            if (existing !in 0L..limit || length !in -1L..limit || length == 0L) return null
            if (code == 200 && contentRange == null) return PackageResponse(0L, length)
            if (code != 206 || existing == 0L || contentRange == null) return null
            val parts = range.matchEntire(contentRange)?.groupValues ?: return null
            val start = parts[1].toLong()
            val end = parts[2].toLong()
            val total = parts[3].toLong()
            if (start != existing || end < start || total > limit || end != total - 1L ||
                length >= 0L && length != total - start) return null
            return PackageResponse(start, total)
        }
    }
}

/** Extension manifests supply display text. Never interpret it as a path or a file suffix. */
fun packageFilename(name: String, version: String): String {
    val label = name.map { c -> if (c.isLetterOrDigit() || c in "-_") c else ' ' }
        .joinToString("").replace(Regex(" +"), " ").take(46).trim()
        .ifEmpty { "Edge" }
    val suffix = version.takeIf { it.matches(Regex("[0-9]{1,5}(?:[.][0-9]{1,5}){0,3}")) }
    return label + (suffix?.let { " - $it" } ?: "") + ".crx"
}
