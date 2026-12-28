package silverpoetry.rainium.browser

import silverpoetry.rainium.address.WebAddress

/** Only a resolved Android recipient can be selected. No URL, referrer or Intent in UI state. */
class AppRecipient(val packageId: String, val label: String, val installed: Long)

class AppSelection(val items: List<AppRecipient>) {
    var selected: AppRecipient = items.first()
        private set

    fun select(item: AppRecipient) {
        if (item in items) selected = item
    }
}

class AppLinkPolicy(
    private val source: WebAddress,
    private val scheme: String,
    private val store: AppDecisions?,
) {
    class Plan(val choices: List<AppRecipient>, val automatic: AppRecipient?)

    // An unencrypted site may ask once or be refused. Never grant it unattended access.
    private val trusted = source.secure || source.loopback
    private fun key(app: AppRecipient) = AppLink(source.origin, scheme, app.packageId)

    fun canRemember(app: AppRecipient) = store != null && trusted && app.installed > 0

    fun plan(candidates: List<AppRecipient>): Plan {
        val allowed = mutableListOf<AppRecipient>()
        val visible = candidates.distinctBy { it.packageId }.filter { item ->
            val link = key(item)
            val decision = store?.find(link)?.takeIf { it.applies(link, item.installed, trusted) }
            if (decision?.choice == SiteRule.ALLOW) allowed += item
            decision?.choice != SiteRule.BLOCK
        }
        return Plan(visible, allowed.singleOrNull())
    }

    /** Save only the app that was shown, after an explicit answer and a successful launch for grants. */
    fun remember(item: AppRecipient, opened: Boolean) {
        val target = store ?: return
        if (opened && !canRemember(item)) return
        val choice = if (opened) SiteRule.ALLOW else SiteRule.BLOCK
        target.remember(AppDecision(key(item), choice, item.installed, System.currentTimeMillis()))
    }
}
