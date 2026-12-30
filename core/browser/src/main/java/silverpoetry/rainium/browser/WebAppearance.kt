package silverpoetry.rainium.browser

/** System preference and optional darkening are separate. A dark private toolbar
 * never discloses private browsing to web content via prefers-color-scheme. */
data class WebAppearance(val night: Boolean, val automatic: Boolean) {
    fun adapt(rule: SiteRule) = when (rule) {
        SiteRule.ALLOW -> true
        SiteRule.BLOCK -> false
        SiteRule.INHERIT, SiteRule.ASK -> automatic
    }
    fun shouldDarken(rule: SiteRule) = night && adapt(rule)
}
