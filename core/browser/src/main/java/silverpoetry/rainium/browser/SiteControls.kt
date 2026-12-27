package silverpoetry.rainium.browser

enum class SiteFeature(val permission: Boolean = false) {
    SCRIPT, SOUND, IMAGES, POPUPS, AUTO_DARK, SENSORS(true), LOCATION(true), CAMERA(true), MICROPHONE(true), CLIPBOARD(true), NOTIFICATIONS(true),
}

sealed interface SiteAction {
    data object StopCapture : SiteAction
    data object ClearData : SiteAction
    /** Call only after naming both the origin and the feature for the user's confirmation. */
    data class Allow(val feature: SiteFeature) : SiteAction
}
enum class SiteActionResult { FINISHED, SUBMITTED, STALE, DENIED, FAILED }
enum class SiteRule { INHERIT, ALLOW, BLOCK }
data class SiteValue(
    val rule: SiteRule, val enabled: Boolean,
    val asks: Boolean = false, val systemGranted: Boolean = true,
)
data class SiteKey(val tab: TabInfo, val origin: String) {
    companion object {
        fun from(tab: TabInfo?, address: String, policy: NavigationPolicy): SiteKey? {
            if (tab == null) return null
            val url = policy.resolve(address) ?: return null
            return SiteKey(tab, url.origin)
        }
    }
}

data class CaptureState(val video: Boolean = false, val audio: Boolean = false, val tab: Boolean = false) {
    val active: Boolean get() = video || audio || tab
}

data class SiteControls(
    val key: SiteKey,
    val values: Map<SiteFeature, SiteValue>,
    val connection: Connection = Connection.UNKNOWN,
    val failure: NetworkProblem? = null,
    val capturing: Set<SiteFeature> = emptySet(),
    val sharingScreen: Boolean = false,
)
