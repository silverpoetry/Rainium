package silverpoetry.rainium.browser

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import javax.net.ssl.HttpsURLConnection

/** Download the original signed file only. Redirects are resolved before opening
 * another connection. The native installer checks the signature and product ID. */
@Throws(IOException::class)
fun EdgeProduct.fetchPackage(version: String, file: File, progress: (Int) -> Unit) {
    if (file.exists() && file.length() > 0L) file.writeBytes(ByteArray(0))
    val buffer = ByteArray(64 * 1024)
    var received = 0L
    var expectedTotal = -1L
    var validator: String? = null
    var attempts = 0
    while (attempts < 4) {
        try {
            var url = request(version)
            var completed = false
            for (hop in 0 until 5) {
                val connection = url.toURL().openConnection() as HttpsURLConnection
                try {
                    connection.instanceFollowRedirects = false
                    connection.useCaches = false
                    connection.connectTimeout = 12_000
                    connection.readTimeout = 20_000
                    connection.setRequestProperty("Accept-Encoding", "identity")
                    if (received > 0L) {
                        connection.setRequestProperty("Range", "bytes=$received-")
                        validator?.let { connection.setRequestProperty("If-Range", it) }
                    }
                    val status = connection.responseCode
                    if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                        url = EdgeProduct.next(url, connection.getHeaderField("Location") ?: throw IOException())
                            ?: throw IOException()
                        continue
                    }
                    val response = PackageResponse.accept(status, received, connection.contentLengthLong,
                        connection.getHeaderField("Content-Range")) ?: throw IOException()
                    val append = response.offset > 0L
                    if (append) {
                        if (expectedTotal > 0L && response.total != expectedTotal) throw IOException()
                    } else {
                        received = 0L
                        expectedTotal = response.total
                        validator = connection.getHeaderField("ETag")?.trim()
                            ?.takeIf { it.isNotEmpty() && !it.startsWith("W/", ignoreCase = true) }
                            ?: connection.getHeaderField("Last-Modified")?.trim()?.takeIf { it.isNotEmpty() }
                    }
                    val total = response.total
                    connection.inputStream.use { input ->
                        FileOutputStream(file, append).buffered().use { output ->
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
                    if (received < 12L || total > 0 && received != total || file.length() != received) {
                        throw IOException()
                    }
                    completed = true
                    break
                } finally {
                    connection.disconnect()
                }
            }
            if (!completed) throw IOException()
            return
        } catch (failure: IOException) {
            attempts++
            if (attempts >= 4 || Thread.currentThread().isInterrupted) {
                file.delete()
                throw failure
            }
            received = if (file.isFile) file.length().coerceAtLeast(0L) else 0L
            if (received > Crx3Package.MAX_FILE || expectedTotal in 1L..<received) {
                file.writeBytes(ByteArray(0))
                received = 0L
                expectedTotal = -1L
                validator = null
            }
            try {
                Thread.sleep(250L * attempts)
            } catch (interrupted: InterruptedException) {
                Thread.currentThread().interrupt()
                file.delete()
                throw IOException(interrupted)
            }
        }
    }
    file.delete()
    throw IOException()
}
