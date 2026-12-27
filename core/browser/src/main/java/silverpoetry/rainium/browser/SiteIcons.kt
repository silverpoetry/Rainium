package silverpoetry.rainium.browser

/** Keys exclude paths, query strings, user information and fragments. */
@JvmInline
value class IconOrigin private constructor(val value: String) {
    val label: String get() = if (value.startsWith("https://"))
        value.removePrefix("https://").removeSuffix(":443") else value.substringAfter("://").removeSuffix(":80")

    companion object {
        fun from(url: String, policy: NavigationPolicy = NavigationPolicy.WEB): IconOrigin? =
            policy.resolve(url)?.let { IconOrigin(it.origin) }
    }
}
