package silverpoetry.rainium.browser

/** Relative durations, not calendar days. Apply the same range to the visit log
 * and the regular Chromium profile. Never include a private window. */
enum class DataPeriod(private val minutes: Long?) {
    MINUTES_15(15), HOUR(60), DAY(24*60), WEEK(7*24*60), FOUR_WEEKS(28*24*60), ALL(null);

    fun since(now: Long): Long {
        require(now >= 0)
        return minutes?.let { (now - it * 60_000L).coerceAtLeast(0) } ?: 0L
    }
}

enum class DataCategory { HISTORY, CACHE, SITES, PERMISSIONS }

/** A storage group, not a document origin. Several ports and schemes can share it. */
data class StoredSite(val host: String, val cookies: Int, val bytes: Long) {
    init { require(host.isNotBlank() && cookies >= 0 && bytes >= 0) }
}

enum class ClearingResult { FINISHED, STALE, BUSY, UNCONFIRMED }

/** Only a regular browser window can request these operations. Every method runs
 * on the UI thread, native work is asynchronous. Close estimates when the page leaves. */
interface BrowsingData {
    /** Canonical Chromium defaults. Writing one leaves every site exception intact. */
    fun permissionDefaults(): Map<SiteFeature, PermissionDefault>?
    fun changeDefault(feature: SiteFeature, rule: SiteRule): Boolean
    /** Read actual regular-profile exceptions. null means unavailable, never "no decisions". */
    fun exceptions(feature: SiteFeature): List<WebsiteRule>?
    /** Never issue a new grant from the historical list. */
    fun changeException(entry: WebsiteRule, rule: SiteRule): Boolean
    /** Only matching, current choices may be removed. Never grant a new permission here. */
    fun reset(entries: Set<WebsiteRule>): ClearingResult
    fun estimate(period: DataPeriod, category: DataCategory, changed: (String) -> Unit): AutoCloseable?
    fun listSites(deliver: (List<StoredSite>?) -> Unit)
    fun clearSite(site: StoredSite, finished: (ClearingResult) -> Unit)
    fun clear(period: DataPeriod, categories: Set<DataCategory>, finished: (ClearingResult) -> Unit)
}
