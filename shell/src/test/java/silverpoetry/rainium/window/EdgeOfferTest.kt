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
    }

    @Test fun privateListingsShowGuidanceWithoutOfferingInstall() {
        val tab = TabInfo(TabId(), BrowsingMode.PRIVATE)
        val id = "abcdefghijklmnopabcdefghijklmnop"
        val privatePage = WindowState(selected = tab, tabs = listOf(tab), connection = Connection.ENCRYPTED,
            address = "https://microsoftedge.microsoft.com/addons/detail/%E8%84%9A%E6%9C%AC%E7%8C%AB-beta/$id?hl=zh-CN")
        assertTrue(privatePage.storeNotice())
        assertFalse(privatePage.extensionOfferPage())
        assertFalse(privatePage.copy(address = "https://microsoftedge.microsoft.com/addons/").storeNotice())
        val chrome = privatePage.copy(address = "https://chromewebstore.google.com/detail/test/$id")
        assertTrue(chrome.storeNotice())
        assertFalse(chrome.extensionOfferPage())
        for (page in listOf(privatePage, chrome)) {
            assertFalse(page.copy(home = true).storeNotice())
            assertFalse(page.copy(extensionManager = true).storeNotice())
            assertFalse(page.copy(address = page.address.replace(".com/", ".com.example/")).storeNotice())
            for (level in Connection.entries.filterNot { it == Connection.ENCRYPTED }) {
                assertFalse(page.copy(connection = level).storeNotice())
            }
        }
        val regular = TabInfo(TabId(), BrowsingMode.REGULAR)
        assertFalse(chrome.copy(selected = regular, tabs = listOf(regular)).storeNotice())
        assertTrue(privatePage.copy(selected = regular, tabs = listOf(regular)).extensionOfferPage())
    }
}
