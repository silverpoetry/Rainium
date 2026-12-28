package silverpoetry.rainium.window

import android.content.SharedPreferences
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import org.json.JSONArray
import silverpoetry.rainium.browser.RainiumRelease
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Device-local, independent of site cookies, accounts, profile exports and the Chromium UA. */
class ReleaseCheck(private val cache: SharedPreferences?) {
    var automatic by mutableStateOf(cache?.all?.get("release_auto") as? Boolean ?: true)
        private set
    var checking by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    private var latest by mutableStateOf(cache?.getString("release_tag", null)?.takeIf {
        RainiumRelease.newer(it) || it == RainiumRelease.BASE
    })
    private var dismissed by mutableStateOf(cache?.getString("release_seen", null))
    private var checked by mutableLongStateOf(cache?.getLong("release_checked", 0L) ?: 0L)
    private var success = cache?.getBoolean("release_ok", false) ?: false

    val upgrade get() = latest?.takeIf { RainiumRelease.newer(it) }
    val notice get() = upgrade?.takeIf { automatic && it != dismissed }
    val status get() = when {
        checking -> "正在检查…"
        failed -> "暂时无法检查，请稍后重试"
        upgrade != null -> "发现新版本 " + upgrade
        latest != null && success -> "已是最新版本"
        else -> "从 GitHub 获取版本信息"
    }

    fun enable(value: Boolean) {
        automatic = value
        cache?.edit()?.putBoolean("release_auto", value)?.apply()
    }

    fun dismiss(tag: String) {
        dismissed = tag
        cache?.edit()?.putString("release_seen", tag)?.apply()
    }

    suspend fun check(manual: Boolean) {
        if (checking || (!manual && (!automatic ||
                !RainiumRelease.due(System.currentTimeMillis(), checked, success)))) return
        checking = true
        try {
            val result = withContext(Dispatchers.IO) {
                try { request() }
                catch (_: java.io.IOException) { null }
                catch (_: org.json.JSONException) { null }
                catch (_: SecurityException) { null }
            }
            if (!manual && !automatic) return
            checked = System.currentTimeMillis()
            success = result != null
            failed = !success
            if (result != null) latest = result
            cache?.edit()?.putString("release_tag", latest)?.putLong("release_checked", checked)
                ?.putBoolean("release_ok", success)?.apply()
        } finally {
            checking = false
        }
    }

    private fun request(): String? {
        val connection = URL(RainiumRelease.API).openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 7000
            connection.readTimeout = 9000
            connection.useCaches = false
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "Rainium-Release-Check")
            if (connection.responseCode != 200) return null
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { input ->
                val data = CharArray(524289)
                var n = 0
                while (n < data.size) {
                    val count = input.read(data, n, data.size - n)
                    if (count < 0) break
                    n += count
                }
                if (n == data.size) return null
                String(data, 0, n)
            }
            val releases = JSONArray(body)
            var found = false
            var best = RainiumRelease.BASE
            for (i in 0 until releases.length()) {
                val release = releases.getJSONObject(i)
                if (release.optBoolean("draft", true)) continue
                val tag = release.optString("tag_name")
                if (tag != best && !RainiumRelease.newer(tag, best)) continue
                val assets = release.optJSONArray("assets") ?: continue
                if ((0 until assets.length()).none {
                    val file = assets.getJSONObject(it)
                    file.optString("state") == "uploaded" && file.optLong("size") > 0 &&
                        file.optString("name") == "Rainium-$tag-arm64-v8a.apk"
                }) continue
                best = tag
                found = true
            }
            return best.takeIf { found }
        } finally {
            connection.disconnect()
        }
    }
}
