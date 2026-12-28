package silverpoetry.rainium.window

import android.content.SharedPreferences
import android.util.Xml
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import silverpoetry.rainium.browser.RainiumRelease
import silverpoetry.rainium.browser.StoreVersion
import java.net.URL
import java.util.function.Consumer
import javax.net.ssl.HttpsURLConnection
import kotlin.coroutines.resume

interface StoreCatalog {
    fun installed(): List<StoreVersion>
    fun productVersion(): String
    fun update(item: StoreVersion, finished: Consumer<String>): Boolean
}

class StoreUpdates(private val prefs: SharedPreferences?) {
    var automatic by mutableStateOf(prefs?.all?.get("store_auto") as? Boolean ?: true)
        private set
    var catalog by mutableStateOf<StoreCatalog?>(null)
    var checking by mutableStateOf(false)
        private set
    var installing by mutableStateOf<String?>(null)
        private set
    var available by mutableStateOf<Map<StoreVersion, String>>(emptyMap())
        private set
    var result by mutableStateOf<String?>(null)
        private set
    private var skipped by mutableIntStateOf(0)
    private var checked by mutableStateOf(false)
    private var empty by mutableStateOf(false)
    private var hidden by mutableStateOf(false)
    val notice get() = automatic && !hidden && available.isNotEmpty()
    val status get() = when {
        catalog == null -> "正在等待普通浏览窗口"
        checking -> "正在检查…"
        installing != null -> "正在请求更新…"
        result != null -> result!!
        !checked -> "检查已安装的 Chrome 和 Edge 商店扩展"
        empty -> "没有可从商店检查的扩展"
        skipped > 0 -> "可更新 ${available.size} 个，${skipped} 个检查失败"
        available.isEmpty() -> "商店扩展已是最新版本"
        else -> "有 ${available.size} 个扩展可以更新"
    }

    fun enable(value: Boolean) {
        automatic = value
        prefs?.edit()?.putBoolean("store_auto", value)?.apply()
    }

    fun dismiss() { hidden = true }

    suspend fun check(manual: Boolean) {
        val source = catalog ?: return
        if (checking || installing != null || (!manual && !automatic)) return
        val now = System.currentTimeMillis()
        if (!manual && !RainiumRelease.due(now, prefs?.getLong("store_time", 0) ?: 0,
                prefs?.getBoolean("store_ok", false) ?: false)) return
        checking = true
        result = null
        try {
            val installed = source.installed()
            val product = source.productVersion()
            val found = linkedMapOf<StoreVersion, String>()
            var failures = 0
            for (group in installed.chunked(3)) {
                if (catalog !== source || (!manual && !automatic)) return
                val versions = coroutineScope {
                    group.map { item -> async(Dispatchers.IO) { readVersion(item, product) } }.awaitAll()
                }
                for ((item, next) in group.zip(versions)) {
                    if (next == null) {
                        failures++
                        available[item]?.let { found[item] = it }
                    } else if (item.upgrade(next)) found[item] = next
                }
            }
            if (catalog !== source || (!manual && !automatic)) return
            val current = source.installed().toSet()
            available = found.filterKeys { it in current }
            skipped = failures
            checked = true
            empty = current.isEmpty()
            hidden = manual
            // Retry unavailable stores sooner. Keep pending upgrades visible after a restart.
            prefs?.edit()?.putLong("store_time", if (installed.isEmpty()) 0L else now)
                ?.putBoolean("store_ok", failures == 0)
                ?.putStringSet("store_pending", available.map { (item, next) ->
                    listOf(item.id, item.version, item.store, next).joinToString("|")
                }.toSet())?.apply()
        } finally { checking = false }
    }

    fun restore() {
        val source = catalog ?: return
        val saved = prefs?.getStringSet("store_pending", null) ?: return
        if (saved.isEmpty()) return
        val installed = source.installed().associateBy { it.id }
        available = saved.mapNotNull { line ->
            val parts = line.split('|')
            if (parts.size != 4) return@mapNotNull null
            val item = installed[parts[0]] ?: return@mapNotNull null
            if (item.version != parts[1] || item.store != parts[2] || !item.upgrade(parts[3])) null
            else item to parts[3]
        }.toMap()
        checked = available.isNotEmpty()
    }

    suspend fun install(item: StoreVersion) {
        val source = catalog ?: return
        if (item !in available || installing != null || checking) return
        installing = item.id
        try {
            val version = withTimeoutOrNull(90_000) {
                suspendCancellableCoroutine<String> { continuation ->
                    if (!source.update(item) { if (continuation.isActive) continuation.resume(it) })
                        continuation.resume("")
                }
            }
            result = if (version != null && item.upgrade(version)) {
                available = available - item
                "已更新至 $version"
            } else "尚未确认安装成功，请在扩展管理中查看"
        } finally { installing = null }
    }

    private fun readVersion(item: StoreVersion, product: String): String? {
        val address = item.endpoint(product) ?: return null
        return try {
            val connection = URL(address).openConnection() as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 6000
                connection.readTimeout = 8000
                connection.useCaches = false
                connection.setRequestProperty("User-Agent", "Rainium-Extension-Check")
                if (connection.responseCode != 200) return null
                val xml = connection.inputStream.bufferedReader(Charsets.UTF_8).use { stream ->
                    val buffer = CharArray(65537)
                    var size = 0
                    while (size < buffer.size) {
                        val count = stream.read(buffer, size, buffer.size - size)
                        if (count < 0) break
                        size += count
                    }
                    if (size == buffer.size) return null
                    String(buffer, 0, size)
                }
                if (xml.contains("<!DOCTYPE", ignoreCase = true)) return null
                val reader = Xml.newPullParser()
                reader.setInput(xml.reader())
                var matches = false
                while (reader.next() != XmlPullParser.END_DOCUMENT) {
                    if (reader.eventType != XmlPullParser.START_TAG) continue
                    if (reader.depth == 2) matches = reader.name == "app" &&
                        reader.getAttributeValue(null, "appid") == item.id &&
                        reader.getAttributeValue(null, "status") == "ok"
                    if (matches && reader.depth == 3 && reader.name == "updatecheck") {
                        return when (reader.getAttributeValue(null, "status")) {
                            "noupdate" -> item.version
                            "ok" -> reader.getAttributeValue(null, "version")?.takeIf(StoreVersion::valid)
                            else -> null
                        }
                    }
                }
                null
            } finally { connection.disconnect() }
        } catch (_: java.io.IOException) { null }
        catch (_: XmlPullParserException) { null }
        catch (_: SecurityException) { null }
    }
}
