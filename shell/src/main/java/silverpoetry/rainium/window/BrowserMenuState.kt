package silverpoetry.rainium.window

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** A fresh transition for each opening. Retain the last page and its anchor until exit finishes. */
internal class BrowserMenuState {
    class Entry(val shortcutId: String?) {
        var extensions by mutableStateOf(shortcutId != null)
            internal set
        val nested get() = extensions && shortcutId == null
    }

    var entry by mutableStateOf(Entry(null))
        private set
    var visible by mutableStateOf(false)
        private set

    fun open(shortcutId: String? = null) {
        entry = Entry(shortcutId)
        visible = true
    }

    fun showExtensions() {
        if (visible) entry.extensions = true
    }

    fun popExtensions(): Boolean {
        if (!visible || !entry.nested) return false
        entry.extensions = false
        return true
    }

    fun dismiss() { visible = false }
}
