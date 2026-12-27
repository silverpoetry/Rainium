package silverpoetry.rainium.browser

import java.io.File
import java.io.IOException
import javax.net.ssl.HttpsURLConnection

/** Download the original signed file only. Redirects are resolved before opening
 * another connection. The native installer checks the signature and product ID. */
@Throws(IOException::class)
fun EdgeProduct.fetchPackage(version: String, file: File, progress: (Int) -> Unit) {
    var url = request(version)
    repeat(5) {
        val connection = url.toURL().openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 12_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("Accept-Encoding", "identity")
            val status = connection.responseCode
            if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                url = EdgeProduct.next(url, connection.getHeaderField("Location") ?: throw IOException())
                    ?: throw IOException()
                return@repeat
            }
            val response = PackageResponse.accept(status, 0L, connection.contentLengthLong,
                connection.getHeaderField("Content-Range")) ?: throw IOException()
            val total = response.total
            var received = 0L
            val buffer = ByteArray(64 * 1024)
            connection.inputStream.use { input ->
                file.outputStream().buffered().use { output ->
                    while (true) {
                        val count = input.read(buffer)
                        if (count == -1) break
                        received += count
                        if (count == 0 || received > Crx3Package.MAX_FILE ||
                            total > 0 && received > total) throw IOException()
                        progress(if (total > 0) (received * 100 / total).toInt() else -1)
                        output.write(buffer, 0, count)
                    }
                }
            }
            if (received < 12 || total > 0 && received != total) throw IOException()
            return
        } finally {
            connection.disconnect()
        }
    }
    throw IOException()
}
