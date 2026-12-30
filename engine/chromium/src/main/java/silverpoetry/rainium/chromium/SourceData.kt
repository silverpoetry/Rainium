package silverpoetry.rainium.chromium

import silverpoetry.rainium.browser.*
import java.util.function.Consumer

/** A detached panel must not be able to edit a different profile or a different website. */
interface SourceProfile {
    fun permissionDefaults(): Map<SiteFeature, PermissionDefault>?
    fun changeDefault(feature: SiteFeature, rule: SiteRule): Boolean
    fun settings(address: String, feature: SiteFeature?, rule: SiteRule?): Map<SiteFeature, SiteValue>?
    fun rules(feature: SiteFeature): List<WebsiteRule>?
    fun resetRule(rule: WebsiteRule): Boolean
    fun changeException(entry: WebsiteRule, rule: SiteRule): Boolean
    fun counter(period: DataPeriod, category: DataCategory, result: Consumer<String>): AutoCloseable?
    fun sites(result: Consumer<List<StoredSite>?>)
    fun removeSite(site: StoredSite, finished: Consumer<ClearingResult>)
    fun erase(period: DataPeriod, categories: Set<DataCategory>, finished: Consumer<ClearingResult>)
}

internal class SourceData(private val profile: SourceProfile, private val valid: () -> Boolean) : BrowsingData {
    private var busy = false
    override fun permissionDefaults() = if (valid()) profile.permissionDefaults() else null
    override fun changeDefault(feature: SiteFeature, rule: SiteRule) =
        !busy && valid() && rule in feature.defaultChoices && profile.changeDefault(feature, rule)

    override fun exceptions(feature: SiteFeature) = if (valid()) profile.rules(feature) else null

    override fun changeException(entry: WebsiteRule, rule: SiteRule): Boolean =
        !busy && valid() && entry.feature.permission && rule != SiteRule.ALLOW &&
            profile.changeException(entry, rule)

    override fun reset(entries: Set<WebsiteRule>): ClearingResult {
        if (busy) return ClearingResult.BUSY
        if (!valid() || entries.isEmpty()) return ClearingResult.STALE
        for ((feature, requested) in entries.groupBy { it.feature }) {
            val current = exceptions(feature) ?: return ClearingResult.UNCONFIRMED
            if (!current.containsAll(requested)) return ClearingResult.STALE
        }
        return if (entries.all(profile::resetRule)) ClearingResult.FINISHED else ClearingResult.UNCONFIRMED
    }

    override fun estimate(period: DataPeriod, category: DataCategory, changed: (String) -> Unit): AutoCloseable? {
        if (!valid()) return null
        var live = true
        val handle = profile.counter(period, category) { if (live && valid()) changed(it) } ?: return null
        return AutoCloseable {
            if (live) {
                live = false
                handle.close()
            }
        }
    }

    override fun listSites(deliver: (List<StoredSite>?) -> Unit) {
        if (!valid()) return deliver(null)
        profile.sites { deliver(if (valid()) it else null) }
    }

    private fun submit(done: (ClearingResult) -> Unit, start: (Consumer<ClearingResult>) -> Unit) {
        if (busy) return done(ClearingResult.BUSY)
        if (!valid()) return done(ClearingResult.STALE)
        busy = true
        var complete = false
        start { result ->
            if (!complete) {
                complete = true
                busy = false
                done(result)
            }
        }
    }

    override fun clearSite(site: StoredSite, finished: (ClearingResult) -> Unit) =
        submit(finished) { profile.removeSite(site, it) }

    override fun clear(period: DataPeriod, categories: Set<DataCategory>, finished: (ClearingResult) -> Unit) {
        if (categories.isEmpty()) return finished(ClearingResult.FINISHED)
        submit(finished) { profile.erase(period, categories, it) }
    }
}
