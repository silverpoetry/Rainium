package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class UploadRequestTest {
    @Test fun cameraIsAnExplicitSingleCategoryAction() {
        fun kind(vararg values: String, capture: Boolean = true, multiple: Boolean = false, extension: Boolean = false) =
            UploadRequest(values.toList(), multiple, capture, extension).captureKind
        assertEquals(CaptureKind.PHOTO, kind("image/*", "IMAGE/JPEG"))
        assertEquals(CaptureKind.VIDEO, kind("video/mp4"))
        assertEquals(CaptureKind.AUDIO, kind("audio/*"))
        assertNull(kind("image/*", capture = false))
        assertNull(kind("image/*", multiple = true))
        assertNull(kind("image/*", extension = true))
        assertNull(kind("image/png", "video/*"))
        assertNull(kind("*/*"))
    }

    @Test fun disallowPartialResultsAndMultipleExtensionArchives() {
        val request = UploadRequest(listOf("text/plain", " text/plain ", "text/**", "../"), true, false, false)
        assertEquals(listOf("text/plain"), request.accepted)
        assertTrue(request.acceptsCount(2))
        assertFalse(request.acceptsCount(0))
        assertFalse(request.acceptsCount(UploadRequest.MAX_FILES + 1))
        assertFalse(UploadRequest(emptyList(), true, false, true).acceptsCount(2))
    }
}
