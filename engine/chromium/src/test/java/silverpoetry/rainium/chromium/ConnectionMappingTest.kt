package silverpoetry.rainium.chromium

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.Connection
import silverpoetry.rainium.browser.NetworkProblem

class ConnectionMappingTest {
    @Test fun failedDocumentAndCancelledNavigationAreDistinct() {
        assertNull(networkProblem(-3))
        assertEquals(NetworkProblem.DISCONNECTED, networkProblem(-356))
        assertNull(networkProblem(0))
        assertEquals(NetworkProblem.REFUSED, networkProblem(-102))
        assertEquals(NetworkProblem.TIMEOUT, networkProblem(-118))
        assertEquals(NetworkProblem.NAME, networkProblem(-105))
        assertEquals(NetworkProblem.NO_INTERNET, networkProblem(-106))
        assertEquals(NetworkProblem.ACCESS, networkProblem(-138))
        assertEquals(NetworkProblem.EMPTY_RESPONSE, networkProblem(-324))
        assertEquals(NetworkProblem.OTHER, networkProblem(-9000))
    }

    @Test fun httpsAloneIsNotEvidenceOfTrust() {
        val https = "https://example.test/"
        assertEquals(Connection.UNKNOWN, connectionFor(https, 999, null))
        assertEquals(Connection.ENCRYPTED, connectionFor(https, 3, null))
        assertEquals(Connection.WARNING, connectionFor(https, 6, null))
        assertEquals(Connection.DANGEROUS, connectionFor(https, 5, null))
        assertEquals(Connection.HTTP, connectionFor("http://localhost:9000", 3, null))
        for (error in listOf(-200, -201, -202, -206, -219)) {
            val failure = checkNotNull(networkProblem(error))
            assertTrue(failure.certificate)
            assertEquals(Connection.DANGEROUS, connectionFor(https, 3, failure))
        }
    }
}
