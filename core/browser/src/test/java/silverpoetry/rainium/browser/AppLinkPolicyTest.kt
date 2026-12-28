package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.address.WebAddress

class AppLinkPolicyTest {
    private val source = WebAddress.parse("https://a.example/news?private=1")!!
    private val first = AppRecipient("org.example.one", "Reader", 5)
    private val second = AppRecipient("org.example.two", "Reader", 7)
    private val all = listOf(first, second)
    private val records = mutableMapOf<AppLink, AppDecision>()
    private val store = object : AppDecisions {
        override fun find(link: AppLink) = records[link]
        override fun entries() = records.values.toList()
        override fun remember(entry: AppDecision) { records[entry.link] = entry }
        override fun forget(entry: AppDecision) = records.remove(entry.link, entry)
        override fun clearSince(since: Long) { records.values.removeAll { it.modified >= since } }
    }
    private val policy = AppLinkPolicy(source, "demo", store)

    @Test fun multiRecipientDenyRemoveAndReinstall() {
        assertNull(policy.plan(all).automatic)
        policy.remember(second, true)
        val grant = store.entries().single()
        assertEquals("https://a.example:443|demo|org.example.two", grant.link.storageKey)
        assertSame(second, policy.plan(all).automatic)
        assertNull(policy.plan(listOf(first)).automatic)
        assertNull(policy.plan(listOf(AppRecipient(second.packageId, second.label, 9))).automatic)
        store.remember(grant.copy(choice = SiteRule.BLOCK))
        assertEquals(listOf(first), policy.plan(all).choices)
        assertTrue(policy.plan(listOf(second)).choices.isEmpty())
        assertTrue(store.forget(store.entries().single()))
        assertEquals(all, policy.plan(all).choices)
        assertNull(policy.plan(all).automatic)
    }

    @Test fun decisionsDoNotCrossSiteProtocolOrMode() {
        policy.remember(first, true)
        policy.remember(second, false)
        val privateWindow = AppLinkPolicy(source, "demo", null)
        assertEquals(all, privateWindow.plan(all).choices)
        assertNull(privateWindow.plan(all).automatic)
        privateWindow.remember(first, false)
        assertSame(first, policy.plan(all).automatic)
        for (other in listOf(AppLinkPolicy(source, "another", store),
            AppLinkPolicy(WebAddress.parse("https://b.example/")!!, "demo", store),
            AppLinkPolicy(WebAddress.parse("https://a.example:9443/")!!, "demo", store))) {
            assertEquals(all, other.plan(all).choices)
            assertNull(other.plan(all).automatic)
        }
        store.clearSince(0)
        assertNull(policy.plan(all).automatic)
    }

    @Test fun ambiguousOrUntrustedAllowNeverLaunchesAutomatically() {
        policy.remember(first, true)
        policy.remember(second, true)
        assertNull(policy.plan(all).automatic)
        val insecure = AppLinkPolicy(WebAddress.parse("http://a.example/")!!, "demo", store)
        insecure.remember(first, true)
        assertFalse(insecure.canRemember(first))
        assertNull(insecure.plan(all).automatic)
        assertFalse(policy.canRemember(AppRecipient("org.example.zero", "Reader", 0)))
    }

    @Test fun rememberIsExplicitAndCancellationIsOneShot() {
        val choices = AppSelection(all)
        choices.select(second)
        choices.select(AppRecipient("org.example.other", "Reader", 8))
        assertSame(second, choices.selected)
        val answers = mutableListOf<Boolean?>()
        val prompt = BrowserPrompt("test", emptyList(), "yes", "no", null, false) { yes, _ -> answers += yes }
            .withApplications(choices)
        prompt.answer(null, false)
        prompt.answer(true, true)
        assertEquals(listOf<Boolean?>(null), answers)
        assertNull(prompt.applications)
    }
}
