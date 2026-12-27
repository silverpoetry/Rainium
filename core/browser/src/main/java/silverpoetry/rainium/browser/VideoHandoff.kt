package silverpoetry.rainium.browser

import java.net.URI

/** Only the authority may be shown before the user chooses the independent player. */
class MediaOrigin private constructor(val authority: String) {
    companion object {
        fun external(document: String, origin: String, policy: NavigationPolicy): MediaOrigin? {
            if (origin.length !in 1..270 || !policy.accepts(document) || !policy.accepts(origin)) return null
            val uri = URI.create(origin)
            if (uri.rawPath.isNotEmpty() || uri.rawQuery != null || uri.rawFragment != null ||
                uri.sameOrigin(URI.create(document))) return null
            if (policy.online) {
                if (!uri.scheme.equals("https", true)) return null
                val host = uri.host.lowercase()
                if (uri.portOrDefault() != 443 || '.' !in host || host.endsWith('.') ||
                    host.substringAfterLast('.').none { it in 'a'..'z' } ||
                    host.substringAfterLast('.') in setOf("local", "localhost", "internal", "lan", "home", "arpa")) return null
            }
            return MediaOrigin(uri.authority.lowercase())
        }
    }

    override fun equals(other: Any?) = other is MediaOrigin && authority == other.authority
    override fun hashCode() = authority.hashCode()
}

private fun URI.portOrDefault() = if (port != -1) port else if (scheme.equals("https", true)) 443 else 80
private fun URI.sameOrigin(other: URI) = scheme.equals(other.scheme, true) &&
    host.equals(other.host, true) && portOrDefault() == other.portOrDefault()

/** Ephemeral, exact resource selected by the player. Never persist it in tab state or logs. */
class DirectMedia private constructor(val uri: URI) {
    val hls: Boolean get() = uri.rawPath.endsWith(".m3u8", ignoreCase = true)

    /** Every secondary HLS resource must stay on the origin explicitly selected for playback. */
    fun permitsChild(candidate: URI): Boolean = hls && candidate.isAbsolute &&
        candidate.host != null && candidate.rawUserInfo == null && candidate.rawFragment == null &&
        candidate.toString().length <= 8192 && candidate.rawAuthority.equals(uri.rawAuthority, true) &&
        uri.sameOrigin(candidate)

    companion object {
        fun from(document: String, resource: String, policy: NavigationPolicy, observed: MediaOrigin? = null): DirectMedia? {
            if (resource.length !in 1..8192 || !policy.accepts(document) || !policy.accepts(resource)) return null
            val page = URI.create(document)
            val video = URI.create(resource)
            if (observed == null) {
                if (!page.sameOrigin(video)) return null
            } else if (MediaOrigin.external(document, video.scheme + "://" + video.rawAuthority, policy) != observed) {
                return null
            }
            if (video.rawFragment != null ||
                video.rawPath.orEmpty().substringAfterLast('.').lowercase() !in setOf("mp4", "webm", "m3u8")) return null
            return DirectMedia(video)
        }
    }
}

data class TransferPoint(val positionMs: Int, val paused: Boolean, val volume: Float, val speed: Float)

/** Main-thread contract. Preparing the native player must leave the page playing. */
interface VideoHandoff {
    /** Display text resolved from the chosen element only after successful handoff. */
    val videoTitle: String? get() = null
    fun source(ready: (DirectMedia?) -> Unit)
    fun take(ready: (TransferPoint?) -> Unit)
    /** A null position rolls back to the original playback state. */
    fun release(positionMs: Int?, paused: Boolean)
}
