package silverpoetry.rainium.browser

/** The update URL never comes from a page, manifest or response. Chromium resolves
 * the installed item's source, extension identity and version in its own profile. */
data class StoreVersion(val id: String, val version: String, val store: String, val name: String) {
    fun endpoint(product: String): String? {
        val service = when (store) {
            "chrome" -> "clients2.google.com/service/update2/crx"
            "edge" -> "edge.microsoft.com/extensionwebstorebase/v1/crx"
            else -> return null
        }
        if (!idPattern.matches(id) || !valid(version) || !engine.matches(product)) return null
        return "https://$service?response=updatecheck&prodversion=$product&acceptformat=crx3" +
            "&x=id%3D$id%26v%3D$version%26uc"
    }

    fun upgrade(remote: String): Boolean {
        if (!valid(version) || !valid(remote)) return false
        val old = version.split('.')
        val next = remote.split('.')
        for (i in 0..3) {
            val a = old.getOrNull(i)?.toInt() ?: 0
            val b = next.getOrNull(i)?.toInt() ?: 0
            if (a != b) return b > a
        }
        return false
    }

    companion object {
        private val idPattern = Regex("[a-p]{32}")
        private val engine = Regex("[0-9]{1,6}([.][0-9]{1,6}){3}")
        private val dotted = Regex("[0-9]{1,5}([.][0-9]{1,5}){0,3}")
        fun valid(value: String) = dotted.matches(value) && value.split('.').all {
            (it.length == 1 || it[0] != '0') && it.toInt() <= 65535
        }
    }
}
