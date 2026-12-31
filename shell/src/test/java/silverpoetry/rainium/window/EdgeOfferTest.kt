package silverpoetry.rainium.window

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.*

class EdgeOfferTest {
    @Test fun onlyOrdinaryVerifiedListingsCanOfferAnInstall() {
        val tab = TabInfo(TabId(), BrowsingMode.REGULAR)
        val id = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        val state = WindowState(selected = tab, tabs = listOf(tab), connection = Connection.ENCRYPTED,
            address = "https://microsoftedge.microsoft.com/addons/detail/扩展/$id?hl=zh-CN")
        assertTrue(state.extensionOfferPage())
        assertEquals(id, EdgeProduct.fromPage(state.address)?.id)
        for (level in Connection.entries.filterNot { it == Connection.ENCRYPTED }) {
            assertFalse(state.copy(connection = level).extensionOfferPage())
        }
        assertFalse(state.copy(home = true).extensionOfferPage())
        assertFalse(state.copy(selected = TabInfo(TabId(), BrowsingMode.PRIVATE)).extensionOfferPage())
        assertFalse(state.copy(address = state.address.replace(".com/", ".com.example/")).extensionOfferPage())
        assertFalse(state.copy(selected = null).extensionOfferPage())
        val privatePage = state.copy(selected = TabInfo(TabId(), BrowsingMode.PRIVATE))
        assertTrue(privatePage.storeNotice())
        assertFalse(privatePage.extensionOfferPage())
        assertFalse(privatePage.copy(address = "https://microsoftedge.microsoft.com/addons/").storeNotice())
        val chrome = privatePage.copy(address = "https://chromewebstore.google.com/detail/test/$id")
        assertTrue(chrome.storeNotice())
        assertFalse(chrome.extensionOfferPage())
        assertFalse(chrome.copy(connection = Connection.entries.first { it != Connection.ENCRYPTED }).storeNotice())
    }
}
