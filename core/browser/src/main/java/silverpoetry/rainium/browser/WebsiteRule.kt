package silverpoetry.rainium.browser

/** One Chromium exception. An embedded origin has its own scope and must not be
 * collapsed into a first-party setting. No page path, search text or cookie here. */
data class WebsiteRule(
    val origin: String,
    val feature: SiteFeature,
    val decision: SiteRule,
    val secondary: String,
    val automatic: Boolean = false,
) {
    override fun toString() = "WebsiteRule($feature,$decision)"
}
