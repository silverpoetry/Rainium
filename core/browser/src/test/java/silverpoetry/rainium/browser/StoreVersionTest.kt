package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class StoreVersionTest {
    private val item = StoreVersion("ab".repeat(16), "1.9.4", "edge", "Extension")
    @Test fun destinationsAreFixedAndMetadataOnly() {
        val version = "159.0.8154.112"
        assertTrue(item.endpoint(version)!!.startsWith("https://edge.microsoft.com/extensionwebstorebase/v1/crx?response=updatecheck"))
        assertTrue(item.copy(store="chrome").endpoint(version)!!.startsWith("https://clients2.google.com/service/update2/crx?"))
        assertNull(item.copy(store="http://test.invalid").endpoint(version))
        assertNull(item.copy(id=item.id + "&x").endpoint(version))
        assertNull(item.endpoint(version + "&q"))
        assertNull(item.copy(version="0&x").endpoint(version))
    }

    @Test fun comparesAllPartsWithoutDowngrading() {
        assertTrue(item.upgrade("1.10.0"))
        assertTrue(item.upgrade("1.9.4.1"))
        for (bad in listOf("1.9.4.0", "1.9", "1.9.3.15", "0002", "2.0.0.0.0", "65536", "2a", "-1"))
            assertFalse(item.upgrade(bad))
    }
}
