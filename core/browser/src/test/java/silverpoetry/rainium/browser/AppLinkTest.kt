package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.address.WebAddress

class AppLinkTest {
    private val link = AppLink("https://notes.example:443", "demo", "org.example.notes")
    private val yes = AppDecision(link, SiteRule.ALLOW, 125, 456)

    @Test fun alternativeIsAnExplicitWebDestinationNeverAnAppOrAnUnrelatedLocalService() {
        val page = WebAddress.parse("https://news.example/article")!!
        val contact = "https://login.example:9443/finish?s=a%2Bb#accept"
        assertEquals(contact, AppLink.webAlternative(page, contact)?.value)
        val local = WebAddress.parse("http://127.0.0.1:8102/source")
        val related = "http://127.0.0.1:8102/web"
        assertEquals(related, AppLink.webAlternative(local, related)?.value)
        assertNull(AppLink.webAlternative(local, "http://127.0.0.1:8103/web"))
        assertNull(AppLink.webAlternative(null, contact))
        for (invalid in listOf(contact.replace("https:", "http:"), page.value, "javascript:test",
            "https://id@news.example/path", "data:text/html,test", "file:///page", "intent://demo",
            "https://127.0.0.1/", "https://192.168.42.8/", "https://[::1]/", "https://one.local/")) {
            assertNull(AppLink.webAlternative(page, invalid))
        }
    }

    @Test fun previousGrantCannotCrossARecipientInstallOriginPortOrProtocol() {
        assertTrue(yes.applies(link, 125, true))
        assertFalse(yes.applies(link.copy(origin = "https://notes.example:444"), 125, true))
        assertFalse(yes.applies(link.copy(origin = "http://notes.example:443"), 125, true))
        assertFalse(yes.applies(link.copy(recipient = "org.example.mail"), 125, true))
        assertFalse(yes.applies(link.copy(scheme = "other"), 125, true))
        assertFalse(yes.applies(link, 126, true))
        assertFalse(yes.applies(link, 125, false))
    }

    @Test fun askIsAPermissionChoiceOnly() {
        assertNull(AppDecision.read(yes.link.storageKey, "ASK|125|456"))
        for (feature in SiteFeature.entries) {
            val choices = feature.defaultChoices
            when {
                feature == SiteFeature.SENSORS -> assertEquals(listOf(SiteRule.ALLOW, SiteRule.BLOCK), choices)
                feature.permission -> assertEquals(listOf(SiteRule.ASK, SiteRule.BLOCK), choices)
                else -> assertTrue(choices.isEmpty())
            }
        }
    }

    @Test fun unverifiedRecipientsCanOnlyBeBlocked() {
        assertThrows(IllegalArgumentException::class.java) { yes.copy(installed = 0) }
        assertThrows(IllegalArgumentException::class.java) { yes.copy(link = link.copy(recipient = "")) }
        val deny = AppDecision(link.copy(recipient = ""), SiteRule.BLOCK, 0, 100)
        assertTrue(deny.applies(deny.link, 0, false))
        assertEquals(deny, AppDecision.read(deny.link.storageKey, deny.storageValue))
        assertEquals(yes, AppDecision.read(link.storageKey, yes.storageValue))
    }

    @Test fun invalidPersistentFieldsCannotAuthorizeOrKeepBrowsingDetails() {
        assertNull(AppDecision.read("https://notes.example:443/path?x=3|a|test", "ALLOW|1|1"))
        assertNull(AppDecision.read(link.storageKey, "ALLOW|0|1"))
        assertNull(AppDecision.read(link.storageKey, "ALLOW|1|x"))
        assertNull(AppDecision.read(link.storageKey + "|extra", "ALLOW|1|2"))
        assertNull(AppDecision.read("http://x:80|demo|test;other", "ALLOW|1|2"))
        assertFalse(yes.toString().contains("example"))
    }
}
