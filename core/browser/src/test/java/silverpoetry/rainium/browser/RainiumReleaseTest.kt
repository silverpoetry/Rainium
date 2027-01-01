package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class RainiumReleaseTest {
    @Test fun firstStableReleaseUpgradesAllEarlierPreviews() {
        assertTrue(RainiumRelease.newer("v1.0.0", "v0.1.0-preview.18"))
        assertTrue(RainiumRelease.newer("v1.0.0", "v1.0.0-preview.1"))
        assertFalse(RainiumRelease.newer("v0.1.0-preview.19", "v1.0.0"))
        assertFalse(RainiumRelease.newer("v1.0.0", "v1.0.0"))
    }

    @Test fun orderUsesRainiumTags() {
        assertTrue(RainiumRelease.newer("v0.1.0-preview.11", "v0.1.0-preview.10"))
        assertFalse(RainiumRelease.newer("v0.1.0-preview.10", "v0.1.0-preview.11"))
        assertTrue(RainiumRelease.newer("v0.1.0-preview.9", "v0.1.0-preview.8"))
        assertTrue(RainiumRelease.newer("v0.1.0-preview.10", "v0.1.0-preview.9"))
        assertTrue(RainiumRelease.newer("v0.1.0", "v0.1.0-preview.20"))
        assertTrue(RainiumRelease.newer("v1.0.0-preview.1", "v0.9.9"))
        assertFalse(RainiumRelease.newer("v0.1.0-preview.21", "v0.1.0"))
        assertFalse(RainiumRelease.newer(RainiumRelease.BASE))
        for (bad in listOf("https://example.test", "v3.0.0/../x", "v99999999999.0.0", "v2.00.0", "v2.0.0-preview.0")) {
            assertFalse(RainiumRelease.newer(bad))
            assertTrue(runCatching { RainiumRelease.page(bad) }.isFailure)
        }
    }

    @Test fun clockChangeAndFailureBackoff() {
        assertTrue(RainiumRelease.due(123, 0, true))
        assertTrue(RainiumRelease.due(123, 124, false))
        assertFalse(RainiumRelease.due(3_600_000, 1, false))
        assertTrue(RainiumRelease.due(3_600_001, 1, false))
        assertFalse(RainiumRelease.due(3_600_001, 1, true))
        assertTrue(RainiumRelease.due(86_400_001, 1, true))
    }
}
