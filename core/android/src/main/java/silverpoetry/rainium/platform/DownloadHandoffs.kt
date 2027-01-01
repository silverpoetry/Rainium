package silverpoetry.rainium.platform

import android.content.Context

/** External intents have no completion callback. Store no path, URL or credentials. */
data class DownloadHandoff(val time: Long, val host: String, val receiver: String) {
    override fun toString() = "DownloadHandoff()"
}

object DownloadHandoffs {
    private const val LIMIT = 80
    private fun store(context: Context) =
        context.applicationContext.getSharedPreferences("download-handoffs", Context.MODE_PRIVATE)

    @Synchronized
    internal fun record(context: Context, host: String, receiver: String) {
        val prefs = store(context)
        val times = prefs.all.keys.mapNotNull(String::toLongOrNull).sortedDescending()
        var stamp = System.currentTimeMillis()
        while (stamp in times) stamp++
        val site = host.take(160).filter { it.isLetterOrDigit() || it in ":-.[]" }
        val editor = prefs.edit().putString(stamp.toString(), "$site\n$receiver")
        times.drop(LIMIT - 1).forEach { editor.remove(it.toString()) }
        editor.apply()
    }

    fun list(context: Context) = store(context).all.mapNotNull { (key, value) ->
        val stamp = key.toLongOrNull() ?: return@mapNotNull null
        if (value !is String || '\n' !in value) return@mapNotNull null
        DownloadHandoff(stamp, value.substringBefore('\n'), value.substringAfter('\n'))
    }.sortedByDescending { it.time }

    fun forget(context: Context, time: Long) = store(context).edit().remove(time.toString()).apply()
}
