package silverpoetry.rainium.window

import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import silverpoetry.rainium.browser.BrowserWindow
import silverpoetry.rainium.browser.VideoAction
import silverpoetry.rainium.browser.StartPage
import silverpoetry.rainium.browser.GlassSoftness
import silverpoetry.rainium.browser.PageReading
import silverpoetry.rainium.browser.VideoPreferences

internal typealias Option = silverpoetry.rainium.browser.BrowserOption

/** Window-local snapshot of user defaults. Never stores browsing data. */
internal class BrowserPreferences(
    private val browser: BrowserWindow,
    private val store: SharedPreferences?,
    private val privateActive: () -> Boolean = { false },
) {
    private fun read() = Option.snapshot(store?.all.orEmpty())
    private var values by mutableStateOf(read())

    var glassSoftness by mutableStateOf(GlassSoftness.read(store?.all.orEmpty()))
        private set

    fun chooseGlassSoftness(percent: Int) {
        val next = percent.coerceIn(0, 100)
        if (next == glassSoftness) return
        store?.edit {
            putInt(GlassSoftness.KEY, next)
            remove(Option.STRONG_GLASS_BLUR.key)
        }
        glassSoftness = next
    }

    var startPage by mutableStateOf(StartPage.read(store?.all?.get(StartPage.KEY)))
        private set
    fun chooseStartPage(page: String) {
        require(StartPage.read(page) == page)
        store?.edit { if (page.isEmpty()) remove(StartPage.KEY) else putString(StartPage.KEY, page) }
        startPage = page
    }

    // While following Android, keep the user's last manual value across Activity recreation.
    // The active scale and all website exceptions remain owned by the Chromium profile.
    fun manualZoom(current: Int): Int = if (get(Option.SYSTEM_ZOOM))
        (store?.all?.get(PageReading.MANUAL_ZOOM) as? Int)
            ?.takeIf { it in PageReading.MIN_ZOOM..PageReading.MAX_ZOOM } ?: current
        else current

    fun followSystemZoom(enabled: Boolean, manual: Int) {
        store?.edit {
            putBoolean(Option.SYSTEM_ZOOM.key, enabled)
            if (enabled) putInt(PageReading.MANUAL_ZOOM, manual) else remove(PageReading.MANUAL_ZOOM)
        }
        values = values + (Option.SYSTEM_ZOOM to enabled)
    }

    private fun readRate() = VideoAction.holdSpeeds.find {
        it.percent == store?.all?.get(VideoPreferences.HOLD_RATE)
    } ?: VideoAction.DOUBLE
    var holdRate by mutableStateOf(readRate())
        private set
    var tools by mutableStateOf(VideoToolbar.read(store?.all.orEmpty()))
        private set
    fun chooseRate(rate: VideoAction) {
        require(rate in VideoAction.holdSpeeds)
        store?.edit { putInt(VideoPreferences.HOLD_RATE, rate.percent) }
        holdRate = rate
    }

    fun arrange(next: VideoToolbar) {
        store?.edit {
            putString(VideoPreferences.TOOLS, next.pinned.joinToString(",") { it.name })
            putString(VideoPreferences.TRANSPORT, next.bottom.joinToString(",") { it.name })
            putString(VideoPreferences.INLINE_TOOLS, next.inline.joinToString(",") { it.name })
        }
        tools = next
    }

    init { applyDefaults() }
    fun reload() {
        values = read()
        glassSoftness = GlassSoftness.read(store?.all.orEmpty())
        startPage = StartPage.read(store?.all?.get(StartPage.KEY))
        holdRate = readRate()
        tools = VideoToolbar.read(store?.all.orEmpty())
        syncPrivateStart()
        applyDefaults()
    }

    private fun syncPrivateStart() {
        val keep = get(Option.KEEP_PRIVATE) && privateActive()
        if (keep) store?.edit { putBoolean(Option.ACTIVE_PRIVATE_KEY, true) }
        else if (store?.contains(Option.ACTIVE_PRIVATE_KEY) == true) store.edit { remove(Option.ACTIVE_PRIVATE_KEY) }
    }

    private fun applyDefaults() {
        browser.defaultDesktop(get(Option.DESKTOP))
        browser.allowSessionRestore(get(Option.RESTORE_TABS))
        browser.enableVideoAssist(get(Option.VIDEO_ASSIST))
        browser.backgroundMediaPlayback(get(Option.BACKGROUND))
    }

    operator fun get(option: Option) = values.getValue(option)
    val privateVisibility get() = silverpoetry.rainium.browser.PrivateVisibility.from(::get)

    fun set(option: Option, value: Boolean) {
        if (get(option) == value) return
        store?.edit {
            putBoolean(option.key, value)
            if (option == Option.KEEP_PRIVATE) {
                if (value && privateActive()) putBoolean(Option.ACTIVE_PRIVATE_KEY, true)
                else remove(Option.ACTIVE_PRIVATE_KEY)
            }
        }
        values = values + (option to value)
        when (option) {
            Option.DESKTOP -> browser.defaultDesktop(value)
            Option.RESTORE_TABS -> browser.allowSessionRestore(value)
            Option.VIDEO_ASSIST -> browser.enableVideoAssist(value)
            Option.BACKGROUND -> browser.backgroundMediaPlayback(value)
            else -> Unit
        }
    }
}
