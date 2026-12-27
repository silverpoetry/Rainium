package silverpoetry.rainium.local

import android.content.Context
import silverpoetry.rainium.browser.AppDecision
import silverpoetry.rainium.browser.AppDecisions
import silverpoetry.rainium.browser.AppLink

/** One process owns the regular browser window. This file is excluded from profile export. */
class LocalAppDecisions(context: Context) : AppDecisions {
    private val app = context.applicationContext
    private val store by lazy { app.getSharedPreferences("website-app-decisions", Context.MODE_PRIVATE) }

    override fun find(link: AppLink): AppDecision? {
        val key = link.storageKey
        val raw = try { store.getString(key, null) } catch (_: ClassCastException) { null }
        return raw?.let { AppDecision.read(key, it) }
    }

    override fun remember(entry: AppDecision) {
        store.edit().putString(entry.link.storageKey, entry.storageValue).apply()
    }

    override fun entries() = store.all.mapNotNull { (key, value) ->
        (value as? String)?.let { AppDecision.read(key, it) }
    }.sortedByDescending { it.modified }

    override fun forget(entry: AppDecision): Boolean {
        if (find(entry.link) != entry) return false
        store.edit().remove(entry.link.storageKey).apply()
        return true
    }

    override fun clearSince(since: Long) {
        val editor = store.edit()
        if (since <= 0) editor.clear()
        else for (item in entries()) if (item.modified >= since) editor.remove(item.link.storageKey)
        editor.apply()
    }
}
