package silverpoetry.rainium.feature.search

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.CookieHandler
import java.net.URL
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import silverpoetry.rainium.search.SuggestionProvider
import silverpoetry.rainium.search.suggestionRows

private const val MAX_BYTES = 48 * 1024

/** Typed text is never a URL, sent to a different engine, or evaluated as script. */
suspend fun fetchSuggestions(provider: SuggestionProvider, term: String): List<String> = withContext(Dispatchers.IO) {
    // Android's HTTP stack is separate from Chromium's cookie store.
    if (CookieHandler.getDefault() != null) return@withContext emptyList()
    val url = URL(provider.endpoint + URLEncoder.encode(term, "UTF-8"))
    try {
        ensureActive()
        val request = url.openConnection() as HttpsURLConnection
        try {
            request.instanceFollowRedirects = false
            request.useCaches = false
            request.connectTimeout = 2400
            request.readTimeout = 2400
            request.setRequestProperty("User-Agent",
                "Mozilla/5.0 (Android) AppleWebKit/537.36 (KHTML, like Gecko) Mobile Safari/537.36 Rainium/1")
            if (request.responseCode != 200 || request.contentLengthLong > MAX_BYTES)
                return@withContext emptyList()
            val json = request.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                while (true) {
                    ensureActive()
                    val size = input.read(buffer)
                    if (size < 0) break
                    if (out.size() + size > MAX_BYTES) return@withContext emptyList()
                    out.write(buffer, 0, size)
                }
                out.toString("UTF-8")
            }
            ensureActive()
            parseSuggestions(provider, term, json)
        } finally {
            request.disconnect()
        }
    } catch (_: IOException) {
        emptyList()
    } catch (_: JSONException) {
        emptyList()
    } catch (_: SecurityException) {
        emptyList()
    }
}

private fun parseSuggestions(provider: SuggestionProvider, term: String, json: String): List<String> {
    val baidu = provider == SuggestionProvider.BAIDU
    val items = if (baidu) {
        val result = JSONObject(json)
        if (!term.equals(result.optString("q"), ignoreCase = true)) return emptyList()
        result.optJSONArray("g")
    } else {
        val result = JSONArray(json)
        if (!term.equals(result.optString(0), ignoreCase = true)) return emptyList()
        result.optJSONArray(1)
    } ?: return emptyList()
    return suggestionRows(term, (0 until items.length()).asSequence().mapNotNull { i ->
        (if (baidu) items.optJSONObject(i)?.opt("q") else items.opt(i)) as? String
    })
}
