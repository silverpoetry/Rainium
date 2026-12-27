package silverpoetry.rainium.documents

import org.junit.Assert.*
import org.junit.Test

class DocumentGrantTest {
    private fun accepted(scheme: String = "content", authority: String = "com.example.files",
                         path: String = "/document/12", mime: String = "application/pdf", flags: Int = 1,
                         grant: Boolean = true) =
        DocumentGrant.accepts(scheme, authority, path, mime, "silverpoetry.rainium", flags, grant)

    @Test fun onlyExplicitExternalReadGrants() {
        for (scheme in listOf("file", "http", "data", "javascript", "android.resource"))
            assertFalse(accepted(scheme = scheme))
        for (bad in listOf("", "silverpoetry.rainium.capture", "a%40b", "0@files", "example.net:4222"))
            assertFalse(accepted(authority = bad))
        for (mime in listOf("*/*", "text/*", "application/octet-stream", "application/vnd.android.package-archive"))
            assertFalse(accepted(mime = mime))
        for (flag in listOf(0, 2, 64, 128)) assertFalse(accepted(flags = flag))
        assertFalse(accepted(path = "/\u0000"))
        assertFalse(accepted(grant = false))
        for (mime in listOf("application/pdf", "image/png", "text/html", "application/xml", "application/json"))
            assertTrue(accepted(mime = mime))
    }
}
