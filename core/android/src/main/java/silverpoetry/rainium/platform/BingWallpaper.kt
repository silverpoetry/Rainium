package silverpoetry.rainium.platform

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URL
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import javax.net.ssl.HttpsURLConnection
import org.json.JSONException
import org.json.JSONObject

/** Labels are display data. Only the image identifier can enter a request. */
class BingPhoto internal constructor(
    internal val path: String, val date: LocalDate, val title: String, val credit: String,
) {
    val location = credit.substringBefore(" (©").trim()
    val author = credit.substringAfterLast(" (©", "").removeSuffix(")").trim()
}

/** One explicit gallery visit. No browser tabs, scheduled refresh or persisted addresses. */
object BingWallpaper {
    private const val origin = "https://cn.bing.com"
    private const val archive = "/HPImageArchive.aspx?format=js&idx=0&n=7&mkt=zh-CN"
    private val imageId = Regex("""/th\?id=OHR\.[a-zA-Z0-9._-]{1,160}""")

    fun week(): List<BingPhoto> {
        val entries = try {
            JSONObject(get(archive, 128 * 1024).toString(Charsets.UTF_8)).getJSONArray("images")
        } catch (invalid: JSONException) {
            throw IOException("Invalid Bing image archive", invalid)
        }
        fun String.label(limit: Int) = filterNot(Char::isISOControl).trim().take(limit).trimEnd { it.isHighSurrogate() }
        val photos = (0 until minOf(7, entries.length())).mapNotNull { i ->
            val item = entries.optJSONObject(i) ?: return@mapNotNull null
            val path = item.optString("urlbase")
            if (!imageId.matches(path)) return@mapNotNull null
            val date = try {
                LocalDate.parse(item.optString("enddate"), DateTimeFormatter.BASIC_ISO_DATE)
            } catch (_: DateTimeParseException) { return@mapNotNull null }
            BingPhoto(path, date, item.optString("title").label(80),
                item.optString("copyright").label(512).ifBlank { "Bing" })
        }.distinctBy { it.date }.sortedByDescending { it.date }
        if (photos.isEmpty()) throw IOException("No Bing images")
        return photos
    }

    private fun load(photo: BingPhoto, size: String, limit: Int): Bitmap {
        require(imageId.matches(photo.path))
        return decodeWallpaper(get(photo.path + "_" + size + ".jpg&pid=hp", limit))
    }

    fun thumbnail(photo: BingPhoto) = load(photo, "320x180", 256 * 1024)

    fun preview(photo: BingPhoto) = load(photo, "1366x768", 3 * 1024 * 1024)

    fun fullSize(photo: BingPhoto): WallpaperImage {
        val image = try {
            load(photo, "UHD", 9 * 1024 * 1024)
        } catch (_: IOException) {
            load(photo, "1920x1080", 9 * 1024 * 1024)
        }
        return WallpaperImage(image, photo.credit)
    }

    private fun get(path: String, limit: Int): ByteArray {
        val request = URL(origin + path).openConnection() as HttpsURLConnection
        try {
            request.instanceFollowRedirects = false
            request.connectTimeout = 5000
            request.readTimeout = 8000
            request.useCaches = false
            if (request.responseCode != 200 || request.contentLengthLong > limit)
                throw IOException("Bing image unavailable")
            return request.inputStream.use { input ->
                val data = ByteArrayOutputStream(request.contentLength.coerceIn(8192, limit))
                val buffer = ByteArray(16384)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (count > limit - data.size()) throw IOException("Bing image too large")
                    data.write(buffer, 0, count)
                }
                data.toByteArray()
            }
        } finally {
            request.disconnect()
        }
    }
}
