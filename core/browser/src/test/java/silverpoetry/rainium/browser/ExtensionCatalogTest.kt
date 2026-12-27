package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class ExtensionCatalogTest {
    private val id = "a".repeat(32)
    private val detail = "https://chromewebstore.google.com/detail/extension/$id?hl=zh"

    @Test fun recognizesExactOriginsAndProductIds() {
        for (store in ExtensionCatalog.entries) {
            assertEquals(store, ExtensionCatalog.identify(store.url))
            assertNull(ExtensionCatalog.detailId(store.url))
        }
        assertEquals(id, ExtensionCatalog.detailId(detail))
        assertEquals(id, ExtensionCatalog.detailId("https://microsoftedge.microsoft.com/addons/detail/$id"))
        assertNull(ExtensionCatalog.detailId("https://chromewebstore.google.com/search/$id"))
        assertNull(ExtensionCatalog.identify("https://microsoftedge.microsoft.com/addons.evil/"))
        assertNull(ExtensionCatalog.identify("https://chromewebstore.google.com.invalid/detail/$id"))
        assertNull(ExtensionCatalog.identify("https://chromewebstore.google.com:8443/detail/$id"))
        assertNull(ExtensionCatalog.identify("http://chromewebstore.google.com/detail/$id"))
    }

    @Test fun oneTerminalDecisionAndNoFalsePermissionClaims() {
        for (action in listOf(true, false, null)) {
            val answers = mutableListOf<Boolean?>()
            val prompt = ExtensionConfirmation.prompt(detail, "添加\u202e \n示例", "添加扩展程序", "取消", answers::add)!!
            assertEquals("添加 示例", prompt.title)
            assertTrue(prompt.paragraphs.any { id in it })
            prompt.answer(action, false)
            prompt.answer(true, false)
            assertEquals(listOf(action), answers)
        }
        assertNull(ExtensionConfirmation.prompt("http://host.invalid", "安装", "确认", "") {})
        assertNull(ExtensionConfirmation.prompt(detail, "", "确认", "返回") {})
        assertNull(ExtensionConfirmation.prompt(detail, "扩展", "", "返回") {})
    }
}
