package silverpoetry.rainium.search

import java.net.URI
import java.security.MessageDigest

/** Unlike an automatically acquired favicon, a chosen image belongs to one engine and origin. */
fun Engine.iconKey(): String {
    val uri = URI.create(template.replace("%s", "x"))
    val scheme = uri.scheme.lowercase()
    val port = if (uri.port != -1) uri.port else if (scheme == "https") 443 else 80
    val binding = listOf(id, scheme, uri.host.lowercase(), port).joinToString("|")
    return MessageDigest.getInstance("SHA-256").digest(binding.toByteArray()).toHexString()
}

interface EngineIcons {
    fun read(engine: Engine): ByteArray?
    fun replace(engine: Engine, png: ByteArray?)
    fun retain(catalog: SearchCatalog)
}
