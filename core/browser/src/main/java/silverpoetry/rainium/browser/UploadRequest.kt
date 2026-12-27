package silverpoetry.rainium.browser

/** One instance per chooser. Identity, not a combination of MIME types, owns cancellation. */
class UploadRequest(types: Collection<String>, val multiple: Boolean, capture: Boolean, val extension: Boolean) {
    val accepted = types.map { it.trim().lowercase() }.filter { MIME.matches(it) }.distinct().take(128)
    val captureKind = when (accepted.map { it.substringBefore('/') }.distinct().singleOrNull()) {
        "image" -> CaptureKind.PHOTO
        "video" -> CaptureKind.VIDEO
        "audio" -> CaptureKind.AUDIO
        else -> null
    }.takeIf { capture && !multiple && !extension }

    fun acceptsCount(count: Int): Boolean = count in 1..if (multiple && !extension) MAX_FILES else 1

    companion object {
        const val MAX_FILES = 256
        private val MIME = Regex("[a-z0-9.+-]{1,100}/(?:[*]|[a-z0-9.+-]{1,127})")
    }
}

enum class CaptureKind { PHOTO, VIDEO, AUDIO }
enum class PickStatus { CHOSEN, CANCELLED, NO_PROVIDER, BUSY, PERMISSION_DENIED, UNREADABLE, TOO_MANY, EXPIRED, NO_SPACE, TIMED_OUT }
