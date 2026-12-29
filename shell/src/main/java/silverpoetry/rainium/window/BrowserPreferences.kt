package silverpoetry.rainium.window

import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import silverpoetry.rainium.browser.BrowserWindow

internal typealias Option = silverpoetry.rainium.browser.BrowserOption

/** Window-local snapshot of user defaults. Never stores browsing data. */
internal class BrowserPreferences(private val browser: BrowserWindow, private val store: SharedPreferences?) {
    private fun read() = Option.snapshot(store?.all.orEmpty())
    private var values by mutableStateOf(read())

    init { applyDefaults() }
    fun reload() {
        values = read()
        applyDefaults()
    }

    private fun applyDefaults() {
        browser.defaultDesktop(get(Option.DESKTOP))
        browser.enableVideoAssist(get(Option.VIDEO_ASSIST))
        browser.backgroundMediaPlayback(get(Option.BACKGROUND))
    }

    operator fun get(option: Option) = values.getValue(option)
    val privateVisibility get() = silverpoetry.rainium.browser.PrivateVisibility.from(::get)

    fun set(option: Option, value: Boolean) {
        if (get(option) == value) return
        store?.edit { putBoolean(option.key, value) }
        values = values + (option to value)
        when (option) {
            Option.DESKTOP -> browser.defaultDesktop(value)
            Option.VIDEO_ASSIST -> browser.enableVideoAssist(value)
            Option.BACKGROUND -> browser.backgroundMediaPlayback(value)
            else -> Unit
        }
    }
}
